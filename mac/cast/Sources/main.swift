import AppKit
import ApplicationServices
import Darwin
import Foundation
import OSLog
import ScreenCaptureKit

private let startupLog = Logger(subsystem: "local.aicodeck.mac.cast", category: "Startup")

private func acquireInstanceLock() -> Int32 {
    var directory = [CChar](repeating: 0, count: Int(PATH_MAX))
    let length = confstr(_CS_DARWIN_USER_TEMP_DIR, &directory, directory.count)
    guard length > 0, length <= directory.count else {
        startupLog.error("Cannot resolve the per-user temporary directory")
        exit(EXIT_FAILURE)
    }
    let path = String(cString: directory) + "local.aicodeck.mac.cast.lock"
    let fd = open(path, O_CREAT | O_RDWR | O_CLOEXEC | O_NOFOLLOW | O_EXLOCK | O_NONBLOCK, 0o600)
    if fd >= 0 { return fd }
    let reason = errno
    if reason == EWOULDBLOCK {
        startupLog.notice("Ignored a duplicate Aico Cast launch")
        exit(EXIT_SUCCESS)
    }
    startupLog.error("Cannot acquire the Aico Cast instance lock (errno \(reason))")
    exit(EXIT_FAILURE)
}

private struct SourceOption {
    let source: CastSource
    let title: String
}

@MainActor
final class CastApp: NSObject, NSApplicationDelegate {
    private let bar = NSStatusBar.system.statusItem(withLength: NSStatusItem.variableLength)
    private let menu = NSMenu()
    private var sharesAgentStatus = false
    private var terminalPromptOpen = false
    private var host: CastHost?
    private var stream: CastStream?
    private var captureTask: Task<Void, Never>?
    private var retiringCaptures = 0
    private var operation: Task<Void, Never>?
    private var operationID = UUID()
    private var extensionTimeout: Task<Void, Never>?
    private var sourceWatch: Task<Void, Never>?
    private var windowFallback: Task<Void, Never>?
    private var lastMirrorDisplayID: CGDirectDisplayID?
    private var current: CastSource?
    private var choices: [String: CastSource] = [:]
    private var working = false
    private var message = "等待 USB 连接"
    private var quality: CastQuality = .standard
    private var localOutput = MacLocalOutput()
    private var powerAlert: NSAlert?
    private let desktopActions = MacCastActions()
    private let diagnostics = CastDiagnostics()
    private var choicesGeneration: UInt64?
    private var offeredExtension = false
    private var wantsControl = true
    private var extensionPrimary: CGDirectDisplayID?
    private var movedWindow: MacCastActions.MovedWindow?
    private var windowAttempt: (previous: CastSource?, previousWindow: MacCastActions.MovedWindow?)?
    private var virtualDisplay: NSObject?
    private var headlessDisplay: NSObject?
    private var headlessID: CGDirectDisplayID?
    private var virtualID: CGDirectDisplayID?
    private var qaMode: String?
    private var testTimer: Timer?
    private var termSignal: DispatchSourceSignal?
    #if CAST_QA
    private var testProfile: VideoMode?
    private var probeWindow: NSWindow?
    private var probeTarget: NSWindow?
    #endif

    func applicationDidFinishLaunching(_ notification: Notification) {
        signal(SIGTERM, SIG_IGN)
        let term = DispatchSource.makeSignalSource(signal: SIGTERM, queue: .main)
        term.setEventHandler { NSApp.terminate(nil) }
        term.resume()
        termSignal = term
        if let icon = Bundle.main.image(forResource: "MenuTemplate") {
            icon.isTemplate = true
            icon.size = NSSize(width: 18, height: 18)
            bar.button?.image = icon
            bar.button?.toolTip = "Aico Cast"
            bar.button?.setAccessibilityLabel("Aico Cast")
        } else { bar.button?.title = "Aico Cast" }
        bar.menu = menu
        menu.autoenablesItems = false
        let dnc = DistributedNotificationCenter.default()
        dnc.addObserver(self, selector: #selector(stopForLock), name: .init("com.apple.screenIsLocked"), object: nil)
        NSWorkspace.shared.notificationCenter.addObserver(
            self, selector: #selector(applicationActivated(_:)), name: NSWorkspace.didActivateApplicationNotification,
            object: nil)
        NSWorkspace.shared.notificationCenter.addObserver(
            self, selector: #selector(stopForLock), name: NSWorkspace.sessionDidResignActiveNotification, object: nil)
        NotificationCenter.default.addObserver(self, selector: #selector(displayChanged),
            name: NSApplication.didChangeScreenParametersNotification, object: nil)
        rebuild()
        #if CAST_QA
        let profiles = CommandLine.arguments.filter { $0.hasPrefix("--test-profile=") }
        if let profile = profiles.first {
            guard profiles.count == 1, CommandLine.arguments.contains("--test-pattern"),
                  !CommandLine.arguments.contains("--low"),
                  let mode = VideoMode(testProfile: String(profile.dropFirst("--test-profile=".count))) else {
                testFailure(CastError("使用 --test-pattern --test-profile=H0|H1|H2|H3|H4"))
                return
            }
            testProfile = mode
        }
        #endif
        if CommandLine.arguments.contains("--test-pattern") {
            qaMode = "pattern"
            quality = CommandLine.arguments.contains("--low") ? .low : .standard
            begin(.pattern)
            return
        }
        #if CAST_QA
        if let test = ["desktop", "window", "extend", "switch"].first(where: { CommandLine.arguments.contains("--test-" + $0) }) {
            qaMode = test
            quality = CommandLine.arguments.contains("--low") ? .low : .standard
            if test == "extend" { chooseExtension() }
            else { runDesktopProbe(windowOnly: test == "window") }
            return
        }
        #endif
        if CGPreflightScreenCaptureAccess() {
            startAutomatic()
        } else {
            startControlDeck()
        }
    }

    private func rebuild() {
        menu.removeAllItems()
        add(message, nil)
        if let current, stream != nil { add("正在投送 · " + current.description, nil) }
        add("录屏 · " + (CGPreflightScreenCaptureAccess() ? "已授权" : "待授权") +
            "　辅助功能 · " + (AXIsProcessTrusted() ? "已授权" : "待授权"), nil)
        menu.addItem(.separator())
        if host != nil || working { add("停止投屏和自动连接", #selector(stopFromMenu)) }
        else {
            add("开始自动连接", #selector(startAutomatic))
            add("仅连接 Control Deck", #selector(startControlDeck))
        }
        if !working {
            add("镜像 Mac 显示器…", #selector(chooseDisplay))
            add("启用独立扩展屏", #selector(chooseExtension))
            add("选择 Mac 窗口…", #selector(chooseWindow))
            menu.addItem(.separator())
            add("触屏控制", #selector(toggleControl)).state = wantsControl ? .on : .off
            let qualityMenu = NSMenu()
            let item = add("投屏画质", nil)
            menu.setSubmenu(qualityMenu, for: item)
            item.isEnabled = true
            for option in CastQuality.allCases {
                let choice = NSMenuItem(title: option.title, action: #selector(chooseQuality(_:)), keyEquivalent: "")
                choice.target = self
                choice.tag = Int(option.rawValue)
                choice.state = option == quality ? .on : .off
                qualityMenu.addItem(choice)
            }
            if stream != nil && (localOutput.isMutedByCast || localOutput.canMute) {
                add(localOutput.isMutedByCast ? "恢复 Mac 本机出声" : "静音 Mac 本机输出",
                    #selector(toggleLocalOutput))
            }
        }
        menu.addItem(.separator())
        add("共享 LocalAiMux 本地状态", #selector(toggleAgentStatus)).state = sharesAgentStatus ? .on : .off
        add("保存当前窗口布局", #selector(saveWorkspace))
        add("恢复已保存窗口布局", #selector(restoreWorkspace))
        add("导出本地诊断…", #selector(exportDiagnostics))
        add("退出 Aico Cast", #selector(quit))
    }

    @discardableResult
    private func add(_ title: String, _ action: Selector?) -> NSMenuItem {
        let item = NSMenuItem(title: title, action: action, keyEquivalent: "")
        item.target = self
        item.isEnabled = action != nil
        menu.addItem(item)
        return item
    }

    @objc private func chooseQuality(_ item: NSMenuItem) {
        guard let next = CastQuality(rawValue: UInt8(clamping: item.tag)), next != quality else { return }
        quality = next
        if let current, host != nil { install(current) }
        rebuild()
    }

    @objc private func saveWorkspace() {
        message = desktopActions.rememberWorkspace()
        rebuild()
    }

    @objc private func restoreWorkspace() {
        message = desktopActions.restoreWorkspace()
        rebuild()
    }

    @objc private func toggleAgentStatus() {
        sharesAgentStatus.toggle()
        host?.setProductivity(agentAllowed: sharesAgentStatus, terminalAllowed: wantsControl)
        rebuild()
    }

    private func confirmTerminal(generation: UInt64, sequence: UInt64, reply: @escaping (Bool) -> Void) {
        guard !terminalPromptOpen, host?.awaitingTerminal(generation: generation, sequence: sequence) == true else {
            reply(false)
            return
        }
        let alert = NSAlert()
        alert.messageText = "允许 Pro 8 使用本机终端？"
        alert.informativeText = "当前 USB 会话将获得此 Mac 用户的命令行权限。退出终端或 USB 断开时关闭会话。"
        alert.addButton(withTitle: "取消")
        alert.addButton(withTitle: "允许本次")
        NSApp.activate(ignoringOtherApps: true)
        terminalPromptOpen = true
        let allowed = alert.runModal() == .alertSecondButtonReturn
        terminalPromptOpen = false
        reply(allowed)
    }

    @objc private func toggleControl() {
        wantsControl.toggle()
        if let host {
            host.setProductivity(agentAllowed: sharesAgentStatus, terminalAllowed: wantsControl)
            let allowed = canControl(prompt: true)
            host.select(current, mode: VideoMode(size: current?.size ?? .zero, quality: quality),
                        allowControl: allowed, reason: "正在应用触控设置…")
        }
        rebuild()
    }

    @objc private func quit() { NSApp.terminate(nil) }
    @objc private func exportDiagnostics() {
        let panel = NSSavePanel()
        panel.nameFieldStringValue = "aico-cast-diagnostics.json"
        panel.begin { [weak self] result in
            guard let self, result == .OK, let url = panel.url else { return }
            do { try self.diagnostics.export(to: url) }
            catch { self.alert("导出失败", "无法写入所选位置") }
        }
    }
    @objc private func chooseDisplay() { chooseSource(window: false) }
    @objc private func chooseWindow() { chooseSource(window: true) }
    @objc private func stopFromMenu() { stop("已停止自动连接") }
    @objc private func stopForLock() {
        if host != nil || working { stop("Mac 已锁定，请重新开始投屏") }
    }

    @objc private func applicationActivated(_ notification: Notification) {
        if let app = notification.userInfo?[NSWorkspace.applicationUserInfoKey] as? NSRunningApplication {
            host?.inputFocusChanged(to: app.processIdentifier)
        }
    }

    @objc private func displayChanged() {
        guard host != nil, !working, qaMode == nil else { return }
        guard case .screen(let screen) = current else { return }
        if screen.displayID == headlessID, onlineDisplayIDs()?.contains(where: { $0 != headlessID }) == true {
            Task {
                let displays = (try? await self.shareable().displays) ?? []
                guard self.current?.displayID == screen.displayID,
                      let desktop = self.activeMirror(in:displays), desktop.displayID != self.headlessID else { return }
                self.install(.screen(desktop), reason: "已接入桌面")
                self.headlessID = nil
                self.headlessDisplay = nil
            }
            return
        }
        let id = screen.displayID
        guard CGDisplayIsActive(id) != 0 else {
            returnToMirror(reason: "显示器已断开，正在恢复镜像…", resumed: "显示器已断开，已恢复镜像")
            return
        }
        host?.releaseInput()
        if CGDisplayBounds(id).size != screen.frame.size {
            runChoice {
                let updated = try await self.shareable().displays.first(where: { $0.displayID == id })
                try Task.checkCancellation()
                if let updated { self.install(.screen(updated), reason: "正在同步显示器尺寸…") }
                else { self.returnToMirror(reason: "正在恢复镜像…", resumed: "已恢复镜像") }
            }
        }
    }

    private func canCapture() -> Bool {
        if CGPreflightScreenCaptureAccess() || CGRequestScreenCaptureAccess() { return true }
        alert("请授权屏幕录制", "在系统设置 → 隐私与安全性 → 屏幕与系统音频录制中允许 Aico Cast，再重新打开应用。")
        return false
    }

    private func canControl(prompt: Bool) -> Bool {
        guard wantsControl else { return false }
        if AXIsProcessTrusted() { return true }
        guard prompt, qaMode == nil else { return false }
        let key = kAXTrustedCheckOptionPrompt.takeUnretainedValue() as String
        return AXIsProcessTrustedWithOptions([key: true] as CFDictionary)
    }

    @objc private func startAutomatic() {
        guard canCapture() else { return }
        runChoice {
            let displays = (try? await self.shareable().displays) ?? []
            try Task.checkCancellation()
            if let source = self.activeMirror(in: displays) { self.startOrSwitch(.screen(source), retryADB: true) }
            else if self.host == nil { self.begin(nil, autoMirror: true, retryADB: true) }
            else { self.returnToMirror(reason: "等待可用的 Mac 桌面…", resumed: "已恢复镜像") }
        }
    }

    @objc private func chooseExtension() { activateExtension() }

    private func activateExtension(onFailure: ((String) -> Void)? = nil) {
        if let onFailure, !CGPreflightScreenCaptureAccess() {
            onFailure("扩展屏不可用，请检查 Mac 录屏权限")
            return
        }
        guard canCapture() else { return }
        runChoice(onFailure: onFailure) {
            let screen = try await self.ensureExtension()
            #if CAST_QA
            if self.qaMode == "extend" {
                guard let target = self.nsScreen(screen.displayID) else { throw CastError("扩展屏未出现在 NSScreen") }
                print("TEST_EXTENDED id=\(screen.displayID) main=\(CGMainDisplayID()) bounds=\(CGDisplayBounds(screen.displayID))")
                self.probeWindow = DesktopProbe.on(target)
            }
            #endif
            self.startOrSwitch(.screen(screen))
        }
    }

    private func ensureExtension() async throws -> SCDisplay {
        try Task.checkCancellation()
        let originalPrimary = extensionPrimary ?? CGMainDisplayID()
        let displayID: CGDirectDisplayID
        let created: Bool
        if let virtualID, CGDisplayIsActive(virtualID) != 0 {
            displayID = virtualID
            created = false
        } else {
            var id: CGDirectDisplayID = 0
            guard let display = AicoCreateVirtualDisplay("Aico Deck Pro 8", &id) else {
                throw CastError("无法创建独立扩展屏")
            }
            virtualDisplay = display
            virtualID = id
            extensionPrimary = originalPrimary
            displayID = id
            created = true
        }
        var confirmed = false
        defer {
            if !confirmed && created && virtualID == displayID {
                releaseExtension()
            }
        }
        var configured = !created
        for _ in 0..<12 {
            try Task.checkCancellation()
            if !configured,
               let modes = CGDisplayCopyAllDisplayModes(displayID, nil) as? [CGDisplayMode],
               let mode = modes.first(where: { $0.width == 1280 && $0.height == 800 }) {
                configured = true
                if CGDisplayBounds(displayID).size != CGSize(width: 1280, height: 800) {
                    _ = CGDisplaySetDisplayMode(displayID, mode, nil)
                    try await Task.sleep(for: .milliseconds(250))
                }
            }
            if created, CGMainDisplayID() == displayID, CGDisplayIsActive(originalPrimary) != 0 {
                var config: CGDisplayConfigRef?
                if CGBeginDisplayConfiguration(&config) == .success, let config {
                    let width = Int32(CGDisplayBounds(displayID).width)
                    let virtual = CGConfigureDisplayOrigin(config, displayID, -width, 0)
                    let physical = CGConfigureDisplayOrigin(config, originalPrimary, 0, 0)
                    if virtual == .success && physical == .success {
                        _ = CGCompleteDisplayConfiguration(config, .forSession)
                        try await Task.sleep(for: .milliseconds(250))
                    } else { _ = CGCancelDisplayConfiguration(config) }
                }
            }
            let content = try await shareable()
            try Task.checkCancellation()
            if let screen = content.displays.first(where: { $0.displayID == displayID }),
               !screen.frame.isEmpty, CGDisplayIsActive(originalPrimary) != 0,
               CGDisplayIsInMirrorSet(displayID) == 0, CGMainDisplayID() == originalPrimary,
               originalPrimary != displayID {
                confirmed = true
                return screen
            }
            try await Task.sleep(for: .milliseconds(250))
        }
        throw CastError("独立扩展屏不可用：未能保留原主显示器")
    }

    private func releaseExtension() {
        extensionTimeout?.cancel()
        extensionTimeout = nil
        if let attempt = windowAttempt {
            windowAttempt = nil
            attempt.previousWindow?.restore()
        }
        movedWindow?.restore()
        movedWindow = nil
        virtualID = nil
        virtualDisplay = nil
        extensionPrimary = nil
    }

    private func autoWindow(_ window: SCWindow, generation: UInt64, host: CastHost) async throws {
        guard CGPreflightScreenCaptureAccess(), AXIsProcessTrusted(), host.allowsInput(generation)
        else { throw CastError("自动移窗需要 Mac 录屏和辅助功能权限") }
        if movedWindow?.id == window.windowID { install(.window(window)); return }
        let previous = current
        let previousWindow = movedWindow
        let virtualBefore = virtualID
        var placed: MacCastActions.MovedWindow?
        var committed = false
        defer {
            if !committed {
                placed?.restore()
                if virtualBefore == nil && movedWindow == nil { releaseExtension() }
            }
        }
        let display = try await ensureExtension()
        try Task.checkCancellation()
        guard self.host === host, host.allowsInput(generation), let screen = nsScreen(display.displayID),
              CGMainDisplayID() == extensionPrimary else { throw CastError("已取消窗口切换") }
        let bounds = CGDisplayBounds(display.displayID)
        let visible = screen.visibleFrame
        let usable = CGRect(x: bounds.minX + visible.minX-screen.frame.minX,
                            y: bounds.minY + screen.frame.maxY-visible.maxY,
                            width: visible.width, height: visible.height)
        placed = try desktopActions.moveSelectedWindow(window, to: display.displayID, usable: usable)
        let refreshed = try await shareable().windows.first {
            $0.windowID == window.windowID && $0.owningApplication?.processID == placed?.owner
        }
        try Task.checkCancellation()
        guard self.host === host, host.allowsInput(generation), let refreshed, let placed,
              CGMainDisplayID() == extensionPrimary,
              let actual = CastSource.windowBounds(placed.id, owner: placed.owner),
              MacCastActions.closeFrame(actual, placed.placed) else { throw CastError("移窗后无法确认所选窗口") }
        if let owner = NSRunningApplication(processIdentifier: placed.owner) { owner.activate(options: []) }
        movedWindow = placed
        windowAttempt = (previous, previousWindow)
        committed = true
        install(.window(refreshed), reason: "正在显示已移入扩展屏的窗口…")
    }

    private func finishWindowAttempt() {
        let previous = windowAttempt?.previousWindow
        windowAttempt = nil
        previous?.restore()
    }

    private func failWindowAttempt(_ reason: String) -> Bool {
        guard let attempt = windowAttempt else { return false }
        windowAttempt = nil
        movedWindow?.restore()
        movedWindow = attempt.previousWindow
        if let previous = attempt.previous {
            install(previous, reason: reason)
        } else {
            returnToMirror(reason: reason)
        }
        return true
    }

    private func nsScreen(_ id: CGDirectDisplayID) -> NSScreen? {
        NSScreen.screens.first {
            ($0.deviceDescription[NSDeviceDescriptionKey("NSScreenNumber")] as? NSNumber)?.uint32Value == id
        }
    }

    private func shareable() async throws -> SCShareableContent {
        try await SCShareableContent.excludingDesktopWindows(true, onScreenWindowsOnly: true)
    }

    private func runChoice(onFailure: ((String) -> Void)? = nil, _ act: @escaping () async throws -> Void) {
        operation?.cancel()
        working = true
        rebuild()
        operation = Task {
            do { try await act() }
            catch {
                if !Task.isCancelled {
                    if qaMode != nil { testFailure(error); return }
                    message = error.localizedDescription
                    onFailure?(message)
                }
            }
            if !Task.isCancelled { working = false; rebuild() }
        }
    }

    private func chooseSource(window: Bool) {
        guard canCapture() else { return }
        runChoice {
            let options = try await self.options().filter {
                if case .window = $0.source { return window }
                return !window
            }
            try Task.checkCancellation()
            if let index = self.choose(window ? "选择投送窗口" : "选择要镜像的显示器", options.map(\.title)) {
                self.startOrSwitch(options[index].source)
            }
        }
    }

    private func options() async throws -> [SourceOption] {
        let content = try await shareable()
        let screens = content.displays.map { display in
            let label = nsScreen(display.displayID)?.localizedName ?? ""
            let name = label.isEmpty ? "显示器 \(display.displayID)" : label
            let prefix = display.displayID == virtualID ? "扩展屏" : "全屏"
            return SourceOption(source: .screen(display), title: prefix + " · " + name)
        }
        let windows = content.windows.filter {
            #if CAST_QA
            if let probeTarget, Int($0.windowID) == probeTarget.windowNumber { return true }
            #endif
            return $0.windowLayer == 0 && $0.frame.width >= 64 && $0.frame.height >= 64
                && $0.owningApplication?.bundleIdentifier != Bundle.main.bundleIdentifier
        }
        return screens + windows.prefix(100).map {
            SourceOption(source: .window($0), title: "窗口 · " +
                ($0.owningApplication?.applicationName ?? "应用") + " · " + ($0.title ?? "未命名"))
        }
    }

    private func sendOptions(to id: UUID, generation: UInt64) {
        Task {
            guard id == operationID, host?.isCurrent(generation) == true else { return }
            let options = (try? await options()) ?? []
            guard id == operationID, host?.isCurrent(generation) == true else { return }
            choices = Dictionary(options.map { ($0.source.key, $0.source) }, uniquingKeysWith: { first, _ in first })
            choicesGeneration = generation
            offeredExtension = virtualID == nil && !options.isEmpty && qaMode == nil
            let enhanced = host?.offersReceiverFeatures(generation) == true
            let favorites = UserDefaults.standard.stringArray(forKey: "castFavoriteSources") ?? []
            var rows: [[String: Any]] = options.map { item in
                var row: [String: Any] = ["id": item.source.key, "title": String(item.title.unicodeScalars.filter { !CharacterSet.controlCharacters.contains($0) }.prefix(150)),
                                           "selected": item.source.key == current?.key]
                if enhanced {
                    row["group"] = item.source.isWindow ? 2 : item.source.displayID == virtualID ? 1 : 0
                    if case .window(let window) = item.source {
                        row["app"] = String((window.owningApplication?.bundleIdentifier ?? "").prefix(100))
                    }
                    row["favorite"] = item.source.favoriteKey.map(favorites.contains) ?? false
                    row["pinnable"] = item.source.favoriteKey != nil &&
                        (item.source.isWindow || item.source.displayID != virtualID)
                }
                return row
            }
            if offeredExtension {
                rows.insert(["id": "extension", "title": "启用独立扩展屏", "selected": false, "group": 1], at: 0)
            }
            let data = (try? JSONSerialization.data(withJSONObject: rows)) ?? Data("[]".utf8)
            host?.sendSources(data, generation: generation)
        }
    }

    private func changeFromReceiver(_ key: String, id: UUID, generation: UInt64) {
        guard operationID == id, host?.isCurrent(generation) == true else { return }
        if key == "mirror", choicesGeneration == generation {
            returnToMirror(reason: "正在切换主屏镜像…", resumed: "已切换主屏镜像")
            return
        }
        if key == "extension", choicesGeneration == generation, offeredExtension {
            offeredExtension = false
            activateExtension { [weak self] reason in
                guard let self, self.operationID == id, self.host?.isCurrent(generation) == true else { return }
                if let display = self.current?.displayID, CGDisplayIsActive(display) == 0 {
                    self.returnToMirror(reason: reason, resumed: "扩展屏不可用，已恢复镜像")
                } else {
                    self.install(self.current, reason: reason)
                }
            }
            return
        }
        guard choicesGeneration == generation, let source = choices[key] else {
            install(current, reason: "该来源已失效")
            return
        }
        if case .window(let window) = source {
            guard CastSource.windowBounds(window.windowID, owner: window.owningApplication?.processID) != nil else {
                install(current, reason: "窗口已关闭或最小化")
                return
            }
            if let host, host.allowsInput(generation), host.offersFocusInput(generation), qaMode == nil {
                runChoice(onFailure: { [weak self, weak host] reason in
                    guard let self, let host, self.host === host, host.isCurrent(generation) else { return }
                    self.install(self.current, reason: reason)
                }) {
                    try await self.autoWindow(window, generation: generation, host: host)
                }
                return
            }
            if host?.allowsInput(generation) == true, canControl(prompt: false),
               let pid = window.owningApplication?.processID {
                NSRunningApplication(processIdentifier: pid)?.activate(options: [])
            }
        } else if let id = source.displayID, CGDisplayIsActive(id) == 0 {
            install(current, reason: "显示器已断开")
            return
        }
        startOrSwitch(source)
    }

    @objc private func toggleLocalOutput() {
        guard stream != nil else { return }
        if !localOutput.toggle() { alert("无法切换本机出声", "当前 Mac 音频输出不支持静音或已由系统静音。") }
        rebuild()
    }

    private func receiverAction(_ action: UInt8, id: UUID, generation: UInt64, sequence: UInt64) {
        guard operationID == id, let host, host.isCurrent(generation) else { return }
        func reply(_ result: UInt8) {
            diagnostics.record("receiver_action", ["action": Int(action), "result": Int(result)])
            host.replyAction(result, sequence: sequence, generation: generation)
        }
        guard powerAlert == nil, !working, let current,
              host.allowsAction(generation), canControl(prompt: false),
              CGPreflightScreenCaptureAccess() else { reply(1); return }

        switch action {
        case 1:
            guard let key = current.favoriteKey, current.displayID != virtualID || current.isWindow
            else { reply(2); return }
            var keys = UserDefaults.standard.stringArray(forKey: "castFavoriteSources") ?? []
            if let index = keys.firstIndex(of: key) { keys.remove(at: index) }
            else { keys.insert(key, at: 0) }
            UserDefaults.standard.set(Array(keys.prefix(24)), forKey: "castFavoriteSources")
            reply(0)
        case 2:
            reply(MacCastActions.shortcut(103) ? 0 : 2) // F11, Show Desktop
        case 3, 5, 6:
            let url: URL?
            switch action {
            case 3: url = URL(fileURLWithPath: "/System/Applications/Mission Control.app")
            case 5: url = NSWorkspace.shared.urlForApplication(withBundleIdentifier: "com.apple.finder")
            default: url = NSWorkspace.shared.urlForApplication(withBundleIdentifier: "com.apple.Safari")
            }
            guard let url, FileManager.default.fileExists(atPath: url.path) else { reply(2); return }
            NSWorkspace.shared.openApplication(at: url, configuration: .init()) { _, error in
                DispatchQueue.main.async { reply(error == nil ? 0 : 2) }
            }
        case 4:
            reply(desktopActions.activate(source: current) ? 0 : 2)
        case 7...10:
            reply(desktopActions.changeWindow(action, source: current, extensionID: virtualID) ? 0 : 2)
        case 11:
            if !MacCastActions.shortcut(12, flags: [.maskControl, .maskCommand]) { reply(2) }
        case 12, 13:
            host.setPowerConfirmation(true)
            let restart = action == 12
            let dialog = NSAlert()
            dialog.messageText = restart ? "确定重新启动这台 Mac？" : "确定关闭这台 Mac？"
            dialog.informativeText = "请先保存打开的文件。继续后将结束投屏，并打开 macOS 的确认窗口。"
            dialog.alertStyle = .warning
            dialog.addButton(withTitle: "取消").keyEquivalent = "\r"
            dialog.addButton(withTitle: "继续").keyEquivalent = ""
            powerAlert = dialog
            NSApp.activate(ignoringOtherApps: true)
            let approved = dialog.runModal() == .alertSecondButtonReturn
            powerAlert = nil
            host.setPowerConfirmation(false)
            guard operationID == id, host.allowsAction(generation), AXIsProcessTrusted() else { return }
            guard approved else { reply(3); return }
            stop("已停止投屏，等待 macOS 系统确认")
            if !MacCastActions.showPowerDialog(restart: restart) {
                alert("无法打开系统确认", "请检查 macOS 的自动化权限，或使用 Mac 的苹果菜单。")
            }
        case 15:
            host.setPowerConfirmation(true)
            let dialog = NSAlert()
            dialog.messageText = "让这台 Mac 睡眠？"
            dialog.informativeText = "继续后将结束投屏会话。"
            dialog.addButton(withTitle: "取消").keyEquivalent = "\r"
            dialog.addButton(withTitle: "睡眠").keyEquivalent = ""
            powerAlert = dialog
            NSApp.activate(ignoringOtherApps: true)
            let approved = dialog.runModal() == .alertSecondButtonReturn
            powerAlert = nil
            host.setPowerConfirmation(false)
            guard operationID == id, host.allowsAction(generation), AXIsProcessTrusted() else { return }
            guard approved else { reply(3); return }
            stop("已停止投屏，正在请求 Mac 睡眠")
            if !MacCastActions.requestSleep() {
                alert("无法请求睡眠", "请使用 Mac 本机的苹果菜单。")
            }
        case 14:
            reply(localOutput.toggle() ? 0 : 2)
            rebuild()
        default: break
        }
    }

    private func startOrSwitch(_ source: CastSource, retryADB: Bool = false) {
        if host != nil { install(source) }
        else { begin(source, retryADB: retryADB) }
    }

    private func install(_ source: CastSource?, reason: String = "正在切换 Mac 投屏来源…") {
        sourceWatch?.cancel()
        windowFallback?.cancel()
        windowFallback = nil
        current = source
        if let displayID = source?.displayID, displayID != virtualID { lastMirrorDisplayID = displayID }
        if qaMode != nil {
            print("TEST_SELECTED " + (source?.key ?? "none"))
            fflush(stdout)
        }
        if let lease = movedWindow, source?.key != "w_" + String(lease.id) {
            finishWindowAttempt()
            lease.restore()
            movedWindow = nil
        }
        if let virtualID, source?.displayID != virtualID, movedWindow == nil { releaseExtension() }
        if let host {
            host.select(source, mode: VideoMode(size: source?.size ?? .zero, quality: quality),
                        allowControl: canControl(prompt: false), reason: reason)
        }
        rebuild()
    }

    @objc private func startControlDeck() {
        guard host == nil, !working else { return }
        begin(nil)
    }

    private func discoverDevices(_ adb: ADB, retry: Bool) async throws -> ADBDeviceList {
        let delays = retry ? [1, 2, 4] : []
        var attempt = 0
        while true {
            try Task.checkCancellation()
            do {
                let devices = try await Task.detached {
                    try Task.checkCancellation()
                    guard adb.canStartServer() else { return nil as ADBDeviceList? }
                    return try adb.devices()
                }.value
                try Task.checkCancellation()
                guard let devices else {
                    if message != ADB.waitingForKeys {
                        startupLog.notice("Waiting for the ADB key volume")
                        message = ADB.waitingForKeys
                        rebuild()
                    }
                    try await Task.sleep(for: .seconds(1))
                    continue
                }
                if retry {
                    startupLog.notice("ADB discovery on attempt \(attempt + 1): \(devices.authorized.count) authorized Pro 8, \(devices.unauthorizedUSB.count) unauthorized USB")
                }
                return devices
            } catch {
                try Task.checkCancellation()
                if retry { startupLog.error("ADB discovery failed on attempt \(attempt + 1)") }
                guard attempt < delays.count else { throw error }
                message = "ADB 暂未就绪，等待第 \(attempt + 1)/\(delays.count) 次重试…"
                rebuild()
                try await Task.sleep(for: .seconds(delays[attempt]))
                attempt += 1
                message = "正在重试 USB 连接…"
                rebuild()
            }
        }
    }

    private func begin(_ source: CastSource?, autoMirror: Bool = false, retryADB: Bool = false) {
        guard let adb = ADB.locate() else {
            stop("找不到 adb")
            if qaMode != nil { testFailure(CastError("找不到 adb")) }
            return
        }
        operation?.cancel()
        working = true
        message = "正在检查 USB 连接…"
        rebuild()
        let id = UUID()
        operationID = id
        operation = Task {
            do {
                let discovery = try await discoverDevices(adb, retry: retryADB)
                let devices = discovery.authorized
                guard operationID == id else { return }
                let selected: ADBDevice?
                if devices.count > 1 {
                    guard let index = choose("选择 USB 设备", devices.map { $0.model + " · " + $0.serial }) else {
                        stop("已取消")
                        return
                    }
                    selected = devices[index]
                } else {
                    selected = devices.first
                }
                guard operationID == id, !Task.isCancelled else { return }
                current = source
                if let displayID = source?.displayID, displayID != virtualID { lastMirrorDisplayID = displayID }
                let defaultMode = VideoMode(size: source?.size ?? .zero, quality: quality)
                #if CAST_QA
                let mode = testProfile ?? defaultMode
                if qaMode == "pattern" {
                    print("TEST_MODE \(mode.width)x\(mode.height)@\(mode.fps) target_bps=\(mode.bitrate)")
                }
                #else
                let mode = defaultMode
                #endif
                let host = CastHost(adb: adb, device: selected, source: source,
                    mode: mode,
                    allowControl: qaMode != "pattern" && canControl(prompt: source != nil),
                    update: { [weak self] status in
                        DispatchQueue.main.async {
                            guard let self, self.operationID == id else { return }
                            self.message = status
                            if self.qaMode != nil { print("TEST_STATUS " + status); fflush(stdout) }
                            self.rebuild()
                        }
                    }, failed: { [weak self] error, generation in
                        DispatchQueue.main.async {
                            guard let self, self.operationID == id else { return }
                            if let generation, self.stream?.generation != generation || self.current == nil { return }
                            if self.qaMode != nil { print("TEST_CAPTURE_ERROR " + error.localizedDescription); fflush(stdout) }
                            if self.failWindowAttempt("窗口采集失败，已恢复原来源") { return }
                            if self.current?.isWindow == true { self.returnToMirror() }
                            else if self.working, self.virtualID != nil { return }
                            else if let display = self.current?.displayID, CGDisplayIsActive(display) == 0 {
                                self.returnToMirror(reason: "显示器已变化…", resumed: "显示器已恢复")
                            } else if self.current?.displayID != nil && self.qaMode == nil && CGPreflightScreenCaptureAccess() {
                                self.returnToMirror(reason: "正在恢复桌面采集…", resumed: "已恢复镜像")
                            } else { self.stop(error.localizedDescription) }
                        }
                    }, peerChanged: { [weak self] generation, activeSource, mode in
                        DispatchQueue.main.async {
                            guard let self, self.operationID == id else { return }
                            self.peerChanged(generation, source: activeSource, mode: mode, operation: id)
                        }
                    }, diagnostics: diagnostics, sourceRequest: { [weak self] generation in
                        DispatchQueue.main.async { self?.sendOptions(to: id, generation: generation) }
                    }, sourceSelected: { [weak self] key, generation in
                        DispatchQueue.main.async { self?.changeFromReceiver(key, id: id, generation: generation) }
                    }, qualitySelected: { [weak self] quality, generation in
                        DispatchQueue.main.async {
                            guard let self, self.operationID == id, self.host?.isCurrent(generation) == true else { return }
                            self.quality = quality
                            self.install(self.current, reason: "正在切换投屏画质…")
                        }
                    }, actionRequested: { [weak self] action, generation, sequence in
                        DispatchQueue.main.async {
                            self?.receiverAction(action, id: id, generation: generation, sequence: sequence)
                        }
                    }, autoLaunch: source != nil || autoMirror,
                    deckRequested: { [weak self] data, generation, sequence in
                        DispatchQueue.main.async {
                            guard let self, self.operationID == id, let host = self.host else { return }
                            Task {
                                await self.runDeckAction(data, generation: generation, sequence: sequence, host: host)
                            }
                        }
                    }, agentAllowed: sharesAgentStatus, terminalAllowed: wantsControl && qaMode == nil,
                    approveTerminal: { [weak self] generation, sequence, reply in
                        DispatchQueue.main.async {
                            guard let self, self.operationID == id else { reply(false); return }
                            self.confirmTerminal(generation: generation, sequence: sequence, reply: reply)
                        }
                    })
                self.host = host
                try host.start()
                working = false
                if autoMirror { returnToMirror(reason: "等待可用的 Mac 桌面…", resumed: "已恢复镜像") }
                else {
                    message = discovery.unauthorizedStatus
                        ?? (source == nil ? "在 Pro 8 打开 Mac 应用直达" : "Aico Cast已就绪，等待 Pro 8")
                }
                rebuild()
                if qaMode != nil {
                    print("TEST_READY")
                    fflush(stdout)
                    let duration = ProcessInfo.processInfo.environment["VIBE_CAST_TEST_SECONDS"]
                        .flatMap(Double.init).map { max(5, min(1900, $0)) } ?? 150
                    testTimer = Timer.scheduledTimer(withTimeInterval: duration, repeats: false) { _ in
                        DispatchQueue.main.async { NSApp.terminate(nil) }
                    }
                }
            } catch {
                guard operationID == id, !Task.isCancelled else { return }
                if qaMode != nil { testFailure(error) }
                else { stop(error.localizedDescription) }
            }
        }
    }

    private func retireStream() {
        guard let capture = stream else { return }
        stream = nil
        retiringCaptures += 1
        capture.stop { [weak self] in
            DispatchQueue.main.async { self?.retiringCaptures -= 1 }
        }
    }

    private func peerChanged(_ generation: UInt64?, source: CastSource?, mode: VideoMode, operation id: UUID) {
        captureTask?.cancel()
        retireStream()
        sourceWatch?.cancel()
        extensionTimeout?.cancel()
        if generation == nil {
            if terminalPromptOpen { NSApp.abortModal() }
            dismissPowerAlert()
            localOutput.restore()
            desktopActions.clear()
            if movedWindow != nil {
                releaseExtension()
                current = nil
                returnToMirror(reason: "Pro 8 已断开，窗口已归位", resumed: "窗口已归位")
            }
            rebuild()
        }
        if generation == nil, let headlessID, current?.displayID == headlessID, host?.hasUSBDevice == false {
            self.headlessID = nil
            headlessDisplay = nil
            returnToMirror(reason: "等待 Pro 8 或可用桌面…", resumed: "已恢复镜像")
        }
        if generation == nil, virtualID != nil {
            extensionTimeout = Task {
                try? await Task.sleep(for: .seconds(8))
                guard !Task.isCancelled, operationID == id else { return }
                releaseExtension()
                install(nil, reason: "Pro 8 已断开，扩展屏已释放")
                startAutomatic()
            }
        }
        guard let generation, let host, host.isCurrent(generation) else { return }
        if host.isDeckSession(generation) {
            if virtualID != nil { install(nil, reason: "已释放独立扩展屏") }
            return
        }
        guard let source else { return }
        if host.isPromotedCast(generation) {
            current = source
            quality = mode.quality
            if let virtualID, source.displayID != virtualID { releaseExtension() }
            if let displayID = source.displayID { lastMirrorDisplayID = displayID }
        }
        let capture = CastStream(source: source, mode: mode, host: host, generation: generation)
        stream = capture
        rebuild()
        captureTask = Task {
            do { try await capture.start() }
            catch {
                guard stream === capture, !Task.isCancelled else { return }
                if failWindowAttempt("窗口采集失败，已恢复原来源") { return }
                if source.isWindow { returnToMirror() }
                else if qaMode == nil && CGPreflightScreenCaptureAccess() {
                    returnToMirror(reason: "正在恢复桌面采集…", resumed: "已恢复镜像")
                } else { stop(error.localizedDescription) }
            }
        }
        if case .window(let window) = source {
            sourceWatch = Task {
                if windowAttempt != nil {
                    for _ in 0..<15 {
                        try? await Task.sleep(for: .milliseconds(200))
                        guard !Task.isCancelled, stream === capture else { return }
                        if host.hasFirstVideo(generation) { finishWindowAttempt(); break }
                    }
                    if windowAttempt != nil {
                        _ = failWindowAttempt("扩展窗口首帧超时，已恢复原来源")
                        return
                    }
                }
                await watchWindow(window, capture: capture)
            }
        }
    }

    private func runDeckAction(_ data: Data, generation: UInt64, sequence: UInt64, host: CastHost) async {
        let isCurrent = { self.host === host && host.acceptsDeckAction(generation: generation, sequence: sequence) }
        guard isCurrent() else { return }
        let reply: (UInt8, (Data, CastSource, VideoMode)?) -> Void = { status, prepared in
            host.finishDeckAction(status, generation: generation, sequence: sequence, prepared: prepared)
        }
        guard let action = DeckAction(data) else { reply(4, nil); return }
        for _ in 0..<15 where retiringCaptures > 0 {
            try? await Task.sleep(for: .milliseconds(100))
            guard isCurrent() else { return }
        }
        guard retiringCaptures == 0 else { reply(7, nil); return }
        guard wantsControl, AXIsProcessTrusted() else { reply(1, nil); return }
        switch action {
        case .volume(let up):
            reply(localOutput.adjustVolume(up: up) ? 0 : 2, nil)
        case .launch(let bundle):
            reply(await DeckAction.launch(bundle) == nil ? 2 : 0, nil)
        case .locate(let bundle):
            reply(DeckAction.locate(bundle) ? 0 : 3, nil)
        case .shortcut(let bundle, let key, let modifiers):
            reply(DeckAction.shortcut(bundle, key: key, modifiers: modifiers) ? 0 : 6, nil)
        case .cast(let bundle, let display, let quality, let nonce):
            guard CGPreflightScreenCaptureAccess() else { reply(5, nil); return }
            guard let app = await DeckAction.launch(bundle) else { reply(2, nil); return }
            for _ in 0..<12 {
                guard isCurrent(), wantsControl, AXIsProcessTrusted() else { reply(1, nil); return }
                guard CGPreflightScreenCaptureAccess() else { reply(5, nil); return }
                if let content = try? await shareable(),
                   let source = DeckAction.source(content, app: app, display: display, excluding: virtualID),
                   isCurrent(), wantsControl, AXIsProcessTrusted() {
                    reply(0, (nonce, source, VideoMode(size: source.size, quality: quality)))
                    return
                }
                try? await Task.sleep(for: .milliseconds(250))
            }
            reply(3, nil)
        }
    }

    private func watchWindow(_ window: SCWindow, capture: CastStream) async {
        var pendingSize: CGSize?
        while !Task.isCancelled {
            try? await Task.sleep(for: .milliseconds(220))
            guard !Task.isCancelled, stream === capture else { return }
            guard let bounds = CastSource.windowBounds(window.windowID, owner: window.owningApplication?.processID),
                  movedWindow == nil || movedWindow.map({
                      CGDisplayIsActive($0.display) != 0 &&
                      CGDisplayBounds($0.display).contains(CGPoint(x: bounds.midX, y: bounds.midY))
                  }) == true else {
                if !failWindowAttempt("扩展窗口不可用，已恢复原来源") { returnToMirror() }
                return
            }
            if CastSource.sameWindowSize(bounds.size, window.frame.size) {
                pendingSize = nil
                continue
            }
            guard pendingSize == bounds.size else {
                pendingSize = bounds.size
                continue
            }
            let refreshed = try? await shareable().windows.first(where: { $0.windowID == window.windowID })
            guard !Task.isCancelled, stream === capture else { return }
            guard let refreshed, let latest = CastSource.windowBounds(window.windowID, owner: window.owningApplication?.processID),
                  CastSource.sameWindowSize(refreshed.frame.size, latest.size),
                  !CastSource.sameWindowSize(refreshed.frame.size, window.frame.size) else { continue }
            install(.window(refreshed), reason: "正在同步窗口尺寸…")
            return
        }
    }

    private func onlineDisplayIDs() -> [CGDirectDisplayID]? {
        var ids = [CGDirectDisplayID](repeating:0,count:32)
        var count: UInt32 = 0
        guard CGGetActiveDisplayList(UInt32(ids.count), &ids, &count) == .success else { return nil }
        return Array(ids.prefix(Int(count)))
    }

    private func activeMirror(in displays: [SCDisplay]) -> SCDisplay? {
        let active = displays.filter { $0.displayID != virtualID && CGDisplayIsActive($0.displayID) != 0 }
        let desktop = active.filter { $0.displayID != headlessID }
        return desktop.first { $0.displayID == lastMirrorDisplayID } ??
            desktop.first { $0.displayID == CGMainDisplayID() } ?? desktop.first ?? active.first
    }

    private func returnToMirror(reason: String = "窗口不可用，正在返回整屏…",
                                resumed: String = "窗口不可用，已返回整屏") {
        guard windowFallback == nil, let currentHost = host else { return }
        install(nil, reason: reason)
        windowFallback = Task {
            var rounds = 0
            while !Task.isCancelled && self.host === currentHost && current == nil {
                try? await Task.sleep(for: rounds < 8 ? .milliseconds(350) : .seconds(2))
                guard !Task.isCancelled && self.host === currentHost && current == nil else { return }
                guard CGPreflightScreenCaptureAccess() else {
                    self.stop("屏幕录制权限已撤销，请重新授权")
                    return
                }
                let displays = (try? await shareable().displays) ?? []
                guard !Task.isCancelled && self.host === currentHost else { return }
                if let display = activeMirror(in:displays) {
                    windowFallback = nil
                    install(.screen(display), reason: resumed)
                    if display.displayID != headlessID { headlessID = nil; headlessDisplay = nil }
                    return
                }
                rounds += 1
                if rounds >= 8 && headlessDisplay == nil && currentHost.hasUSBDevice && onlineDisplayIDs()?.isEmpty == true {
                    var id: CGDirectDisplayID = 0
                    if let display = AicoCreateVirtualDisplay("Aico Cast · Pro 8", &id) {
                        headlessDisplay = display
                        headlessID = id
                    }
                }
            }
        }
    }

    #if CAST_QA
    private func runDesktopProbe(windowOnly: Bool) {
        runChoice {
            guard CGPreflightScreenCaptureAccess(), AXIsProcessTrusted() else {
                throw CastError("需先授予屏幕录制和辅助功能权限")
            }
            let content = try await self.shareable()
            guard let screen = self.nsScreen(CGMainDisplayID()),
                  let display = content.displays.first(where: { $0.displayID == CGMainDisplayID() }) else {
                throw CastError("无法探测主显示器")
            }
            let window = DesktopProbe.on(screen, fullSize: !windowOnly)
            self.probeWindow = window
            if self.qaMode == "switch" { self.probeTarget = DesktopProbe.on(screen, fullSize: false) }
            if !windowOnly { self.begin(.screen(display)); return }
            for _ in 0..<12 {
                let refreshed = try await self.shareable()
                if let target = refreshed.windows.first(where: { $0.windowID == window.windowNumber }) {
                    self.begin(.window(target))
                    Task {
                        try? await Task.sleep(for: .seconds(18))
                        window.close()
                        print("TEST_WINDOW_CLOSED")
                        fflush(stdout)
                    }
                    return
                }
                try await Task.sleep(for: .milliseconds(250))
            }
            throw CastError("无法定位测试窗口")
        }
    }
    #endif

    private func testFailure(_ error: Error) {
        fputs("TEST_ERROR: " + error.localizedDescription + "\n", stderr)
        stop(error.localizedDescription)
        exit(1)
    }

    private func choose(_ title: String, _ options: [String]) -> Int? {
        guard !options.isEmpty else { alert(title, "没有可用选项"); return nil }
        let alert = NSAlert()
        alert.messageText = title
        alert.addButton(withTitle: "开始")
        alert.addButton(withTitle: "取消")
        let popup = NSPopUpButton(frame: NSRect(x: 0, y: 0, width: 380, height: 28), pullsDown: false)
        popup.addItems(withTitles: options)
        alert.accessoryView = popup
        NSApp.activate(ignoringOtherApps: true)
        return alert.runModal() == .alertFirstButtonReturn ? popup.indexOfSelectedItem : nil
    }

    private func alert(_ title: String, _ detail: String) {
        let alert = NSAlert()
        alert.messageText = title
        alert.informativeText = detail
        NSApp.activate(ignoringOtherApps: true)
        alert.runModal()
    }

    private func dismissPowerAlert() {
        if let powerAlert, NSApp.modalWindow === powerAlert.window { NSApp.abortModal() }
    }

    private func stop(_ next: String) {
        if terminalPromptOpen { NSApp.abortModal() }
        dismissPowerAlert()
        operationID = UUID()
        operation?.cancel()
        operation = nil
        sourceWatch?.cancel()
        windowFallback?.cancel()
        windowFallback = nil
        captureTask?.cancel()
        captureTask = nil
        retireStream()
        host?.stop()
        host = nil
        localOutput.restore()
        desktopActions.clear()
        releaseExtension()
        headlessID = nil
        headlessDisplay = nil
        current = nil
        choices = [:]
        choicesGeneration = nil
        working = false
        message = next
        rebuild()
    }

    func applicationWillTerminate(_ notification: Notification) { stop("已退出") }
}

MainActor.assumeIsolated {
    let instanceLock = acquireInstanceLock()
    defer { close(instanceLock) }
    let app = NSApplication.shared
    let delegate = CastApp()
    app.delegate = delegate
    app.setActivationPolicy(.accessory)
    withExtendedLifetime(delegate) { app.run() }
}
