import AppKit
import ApplicationServices
import CoreAudio
import AudioToolbox

struct MacLocalOutput {
    private var mutedDevice: AudioObjectID?
    var isMutedByCast: Bool { mutedDevice != nil }

    private var defaultDevice: AudioObjectID? {
        var address = AudioObjectPropertyAddress(mSelector: kAudioHardwarePropertyDefaultOutputDevice,
            mScope: kAudioObjectPropertyScopeGlobal, mElement: kAudioObjectPropertyElementMain)
        var device = kAudioObjectUnknown
        var size = UInt32(MemoryLayout<AudioObjectID>.size)
        let status = AudioObjectGetPropertyData(AudioObjectID(kAudioObjectSystemObject), &address, 0, nil, &size, &device)
        return status == noErr && device != kAudioObjectUnknown ? device : nil
    }

    private var muteAddress: AudioObjectPropertyAddress {
        AudioObjectPropertyAddress(mSelector: kAudioDevicePropertyMute,
            mScope: kAudioDevicePropertyScopeOutput, mElement: kAudioObjectPropertyElementMain)
    }

    var canMute: Bool {
        guard let device = defaultDevice else { return false }
        var address = muteAddress
        var settable = DarwinBoolean(false)
        return AudioObjectIsPropertySettable(device, &address, &settable) == noErr && settable.boolValue
    }

    mutating func toggle() -> Bool {
        if isMutedByCast { return restore() }
        guard canMute, let device = defaultDevice, let old = read(device) else { return false }
        guard old == 0, write(1, to: device) else { return false }
        mutedDevice = device
        return true
    }

    @discardableResult
    mutating func restore() -> Bool {
        guard let device = mutedDevice else { return true }
        if read(device) == 0 || write(0, to: device) {
            mutedDevice = nil
            return true
        }
        return false
    }

    func adjustVolume(up: Bool) -> Bool {
        guard let device = defaultDevice else { return false }
        var address = AudioObjectPropertyAddress(mSelector: kAudioHardwareServiceDeviceProperty_VirtualMainVolume,
            mScope: kAudioDevicePropertyScopeOutput, mElement: kAudioObjectPropertyElementMain)
        var value: Float32 = 0
        var size = UInt32(MemoryLayout<Float32>.size)
        guard AudioObjectGetPropertyData(device, &address, 0, nil, &size, &value) == noErr,
              value.isFinite else { return false }
        value = min(1, max(0, value + (up ? 0.0625 : -0.0625)))
        return AudioObjectSetPropertyData(device, &address, 0, nil, size, &value) == noErr
    }

    private func read(_ device: AudioObjectID) -> UInt32? {
        var address = muteAddress
        var value: UInt32 = 0
        var size = UInt32(MemoryLayout<UInt32>.size)
        return AudioObjectGetPropertyData(device, &address, 0, nil, &size, &value) == noErr ? value : nil
    }

    private func write(_ value: UInt32, to device: AudioObjectID) -> Bool {
        var address = muteAddress
        var value = value
        return AudioObjectSetPropertyData(device, &address, 0, nil,
            UInt32(MemoryLayout<UInt32>.size), &value) == noErr
    }
}

@MainActor
final class MacCastActions {
    private struct WindowChange {
        let window: AXUIElement
        let frame: CGRect
        let sourceKey: String
        var minimized: Bool
    }

    private var previous: WindowChange?

    func clear() { previous = nil }

    static func shortcut(_ key: CGKeyCode, flags: CGEventFlags = [], target: pid_t? = nil) -> Bool {
        guard let source = CGEventSource(stateID: .privateState),
              let down = CGEvent(keyboardEventSource: source, virtualKey: key, keyDown: true),
              let up = CGEvent(keyboardEventSource: source, virtualKey: key, keyDown: false) else { return false }
        down.flags = flags
        up.flags = flags
        if let target {
            down.postToPid(target)
            up.postToPid(target)
        } else {
            down.post(tap: .cghidEventTap)
            up.post(tap: .cghidEventTap)
        }
        return true
    }

    static func showPowerDialog(restart: Bool) -> Bool {
        let target = NSAppleEventDescriptor(bundleIdentifier: "com.apple.loginwindow")
        let event = NSAppleEventDescriptor(eventClass: AEEventClass(kCoreEventClass),
            eventID: AEEventID(restart ? kAEShowRestartDialog : kAEShowShutdownDialog),
            targetDescriptor: target, returnID: AEReturnID(kAutoGenerateReturnID),
            transactionID: AETransactionID(kAnyTransactionID))
        do {
            _ = try event.sendEvent(options: [.waitForReply, .canInteract], timeout: 3)
            return true
        } catch { return false }
    }

    static func attribute(_ element: AXUIElement, _ name: String) -> CFTypeRef? {
        var result: CFTypeRef?
        return AXUIElementCopyAttributeValue(element, name as CFString, &result) == .success ? result : nil
    }

    private static func frame(_ window: AXUIElement) -> CGRect? {
        guard let point = attribute(window, kAXPositionAttribute), CFGetTypeID(point) == AXValueGetTypeID(),
              let size = attribute(window, kAXSizeAttribute), CFGetTypeID(size) == AXValueGetTypeID() else { return nil }
        var rect = CGRect.zero
        // The type IDs were verified against AXValue before bridging.
        guard AXValueGetValue(point as! AXValue, .cgPoint, &rect.origin),
              AXValueGetValue(size as! AXValue, .cgSize, &rect.size), !rect.isEmpty else { return nil }
        return rect
    }

    private static func visible(_ frame: CGRect, owner: pid_t, id: CGWindowID? = nil) -> Bool {
        let center = CGPoint(x: frame.midX, y: frame.midY)
        let windows = CGWindowListCopyWindowInfo([.optionOnScreenOnly, .excludeDesktopElements],
            kCGNullWindowID) as? [[String: Any]]
        guard let hit = windows?.first(where: { row in
            guard (row[kCGWindowLayer as String] as? NSNumber)?.intValue == 0,
                  (row[kCGWindowAlpha as String] as? NSNumber)?.doubleValue != 0,
                  let bounds = row[kCGWindowBounds as String] as? [String: Any],
                  let rect = CGRect(dictionaryRepresentation: bounds as CFDictionary) else { return false }
            return rect.contains(center)
        }), (hit[kCGWindowOwnerPID as String] as? NSNumber)?.int32Value == owner else { return false }
        if let id, (hit[kCGWindowNumber as String] as? NSNumber)?.uint32Value != id { return false }
        var element: AXUIElement?
        var hitOwner: pid_t = 0
        return AXUIElementCopyElementAtPosition(AXUIElementCreateSystemWide(), Float(center.x), Float(center.y),
            &element) == .success && element.map { AXUIElementGetPid($0, &hitOwner) == .success && hitOwner == owner } == true
    }

    private func focused(source: CastSource, allowOtherScreen: Bool) -> (AXUIElement, CGRect)? {
        guard let app = NSWorkspace.shared.frontmostApplication, app.processIdentifier != getpid(),
              let raw = Self.attribute(AXUIElementCreateApplication(app.processIdentifier), kAXFocusedWindowAttribute),
              CFGetTypeID(raw) == AXUIElementGetTypeID() else { return nil }
        let window = raw as! AXUIElement
        guard let frame = Self.frame(window) else { return nil }
        switch source {
        case .window(let selected):
            guard selected.owningApplication?.processID == app.processIdentifier,
                  let rect = CastSource.windowBounds(selected.windowID, owner: app.processIdentifier),
                  abs(rect.minX - frame.minX) <= 2, abs(rect.minY - frame.minY) <= 2,
                  abs(rect.width - frame.width) <= 2, abs(rect.height - frame.height) <= 2,
                  Self.visible(frame, owner: app.processIdentifier, id: selected.windowID) else { return nil }
        case .screen(let screen):
            guard allowOtherScreen || CGDisplayBounds(screen.displayID).contains(CGPoint(x: frame.midX, y: frame.midY)),
                  Self.visible(frame, owner: app.processIdentifier) else { return nil }
        case .pattern: return nil
        }
        return (window, frame)
    }

    func activate(source: CastSource) -> Bool {
        if case .window(let window) = source, let owner = window.owningApplication?.processID,
           let frame = CastSource.windowBounds(window.windowID, owner: owner),
           Self.visible(frame, owner: owner, id: window.windowID) {
            return NSRunningApplication(processIdentifier: owner)?.activate(options: []) == true
        }
        if case .screen = source { return Self.shortcut(48, flags: .maskCommand) }
        return false
    }

    func changeWindow(_ command: UInt8, source: CastSource, extensionID: CGDirectDisplayID?) -> Bool {
        if command == 10, let previous {
            let window = previous.window
            if previous.minimized {
                // A minimized source cannot pass the on-screen focus check. Restore
                // only the exact window kept by the earlier successful action.
                guard !source.isWindow || source.key == previous.sourceKey,
                      AXUIElementSetAttributeValue(window, kAXMinimizedAttribute as CFString, kCFBooleanFalse) == .success
                else { return false }
                _ = Self.setFrame(previous.frame, on: window)
                self.previous = nil
                return true
            }
            guard focused(source: source, allowOtherScreen: false)?.0 == window,
                  let currentFrame = Self.frame(window) else { return false }
            guard Self.setFrame(previous.frame, on: window) else {
                _ = Self.setFrame(currentFrame, on: window)
                return false
            }
            self.previous = nil
            return true
        }
        guard command != 10, let (window, frame) = focused(source: source, allowOtherScreen: command == 7) else { return false }
        if command == 9 {
            guard AXUIElementSetAttributeValue(window, kAXMinimizedAttribute as CFString, kCFBooleanTrue) == .success
            else { return false }
        } else {
            let display: CGDirectDisplayID
            if command == 7 {
                guard let extensionID, CGDisplayIsActive(extensionID) != 0 else { return false }
                display = extensionID
            } else {
                var id: CGDirectDisplayID = 0
                var count: UInt32 = 0
                guard CGGetDisplaysWithPoint(CGPoint(x: frame.midX, y: frame.midY), 1, &id, &count) == .success,
                      count == 1 else { return false }
                display = id
            }
            let bounds = CGDisplayBounds(display)
            guard let screen = NSScreen.screens.first(where: {
                ($0.deviceDescription[NSDeviceDescriptionKey("NSScreenNumber")] as? NSNumber)?.uint32Value == display
            }) else { return false }
            let visible = screen.visibleFrame
            let work = CGRect(x: bounds.minX + visible.minX - screen.frame.minX,
                y: bounds.minY + screen.frame.maxY - visible.maxY, width: visible.width, height: visible.height)
            let size = CGSize(width: min(frame.width, work.width), height: min(frame.height, work.height))
            let goal = command == 8 ? work : CGRect(x: work.midX - size.width / 2, y: work.midY - size.height / 2,
                width: size.width, height: size.height)
            guard Self.setFrame(goal, on: window) else {
                _ = Self.setFrame(frame, on: window)
                return false
            }
        }
        let original = previous?.window == window ? previous?.frame ?? frame : frame
        previous = WindowChange(window: window, frame: original, sourceKey: source.key, minimized: command == 9)
        return true
    }

    private struct LayoutWindow: Codable {
        let bundle: String
        let role: String
        let subrole: String
        let frame: CGRect
    }

    private static let workspaceKey = "cast.workspace.v1"

    private static func layoutWindow(_ app: NSRunningApplication, role: String, subrole: String) -> AXUIElement? {
        let element = AXUIElementCreateApplication(app.processIdentifier)
        AXUIElementSetMessagingTimeout(element, 0.15)
        guard let windows = attribute(element, kAXWindowsAttribute) as? [AXUIElement],
              windows.count <= 16 else { return nil }
        let matching = windows.filter {
            AXUIElementSetMessagingTimeout($0, 0.15)
            return attribute($0, kAXRoleAttribute) as? String == role &&
                attribute($0, kAXSubroleAttribute) as? String == subrole
        }
        return matching.count == 1 ? matching.first : nil
    }

    func rememberWorkspace() -> String {
        guard AXIsProcessTrusted() else { return "保存布局需要辅助功能权限" }
        let rows = CGWindowListCopyWindowInfo([.optionOnScreenOnly, .excludeDesktopElements], kCGNullWindowID)
            as? [[String: Any]] ?? []
        var seen = Set<pid_t>()
        var saved: [LayoutWindow] = []
        for row in rows where seen.count < 8 {
            guard (row[kCGWindowLayer as String] as? NSNumber)?.intValue == 0,
                  let pid = (row[kCGWindowOwnerPID as String] as? NSNumber)?.int32Value,
                  pid != getpid(), seen.insert(pid).inserted,
                  let app = NSRunningApplication(processIdentifier: pid), app.activationPolicy == .regular,
                  let bundle = app.bundleIdentifier,
                  let window = Self.layoutWindow(app, role: kAXWindowRole, subrole: kAXStandardWindowSubrole),
                  let frame = Self.frame(window) else { continue }
            saved.append(LayoutWindow(bundle: bundle, role: kAXWindowRole, subrole: kAXStandardWindowSubrole, frame: frame))
        }
        guard !saved.isEmpty, let record = try? JSONEncoder().encode(saved) else { return "没有可保存的单一标准窗口" }
        UserDefaults.standard.set(record, forKey: Self.workspaceKey)
        return "已保存 \(saved.count) 个窗口的位置和尺寸"
    }

    func restoreWorkspace() -> String {
        guard AXIsProcessTrusted() else { return "恢复布局需要辅助功能权限" }
        guard let record = UserDefaults.standard.data(forKey: Self.workspaceKey), record.count <= 8192,
              let entries = try? JSONDecoder().decode([LayoutWindow].self, from: record),
              !entries.isEmpty, entries.count <= 8 else { return "没有可用的窗口布局" }
        let screens = NSScreen.screens.compactMap {
            ($0.deviceDescription[NSDeviceDescriptionKey("NSScreenNumber")] as? NSNumber).map {
                CGDisplayBounds($0.uint32Value)
            }
        }
        var restored = 0
        for entry in entries {
            let apps = NSRunningApplication.runningApplications(withBundleIdentifier: entry.bundle)
            guard apps.count == 1, let app = apps.first,
                  screens.contains(where: { $0.contains(CGPoint(x: entry.frame.midX, y: entry.frame.midY)) }),
                  let window = Self.layoutWindow(app, role: entry.role, subrole: entry.subrole),
                  let previous = Self.frame(window) else { continue }
            if Self.setFrame(entry.frame, on: window) { restored += 1 }
            else { _ = Self.setFrame(previous, on: window) }
        }
        let skipped = entries.count - restored
        return skipped == 0 ? "已恢复 \(restored) 个窗口" :
            "已恢复 \(restored) 个窗口，\(skipped) 个无法匹配或移动（应用、窗口或显示器已变化）"
    }

    private static func setFrame(_ frame: CGRect, on window: AXUIElement) -> Bool {
        var origin = frame.origin
        var size = frame.size
        guard let position = AXValueCreate(.cgPoint, &origin), let dimensions = AXValueCreate(.cgSize, &size),
              AXUIElementSetAttributeValue(window, kAXPositionAttribute as CFString, position) == .success,
              AXUIElementSetAttributeValue(window, kAXSizeAttribute as CFString, dimensions) == .success else { return false }
        // macOS can move a window while resizing it to satisfy another screen's constraints.
        guard AXUIElementSetAttributeValue(window, kAXPositionAttribute as CFString, position) == .success,
              let actual = Self.frame(window) else { return false }
        return abs(frame.minX - actual.minX) <= 2 && abs(frame.minY - actual.minY) <= 2
            && abs(frame.width - actual.width) <= 2 && abs(frame.height - actual.height) <= 2
    }
}
