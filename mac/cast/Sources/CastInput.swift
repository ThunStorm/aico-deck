import AppKit
import ApplicationServices
import Carbon
import ScreenCaptureKit

final class CastInput {
    private let source: CastSource
    static let modifiers: [(CGKeyCode, CGEventFlags)] = [
        (55, .maskCommand), (58, .maskAlternate), (59, .maskControl), (56, .maskShift)
    ]
    static let keys: Set<UInt8> = [
        0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23,
        24, 25, 26, 27, 28, 29, 30, 31, 32, 33, 34, 35, 36, 37, 38, 39, 40, 41, 43, 44, 45,
        46, 47, 48, 49, 51, 53, 96, 97, 98, 99, 100, 101, 103, 109, 111, 115, 116, 117, 118,
        119, 120, 121, 122, 123, 124, 125, 126
    ]
    private var modifierMask: UInt8 = 0
    private var keyOwner: pid_t?
    private var dragOwner: pid_t?
    private var textWork: DispatchWorkItem?
    private var textCompletion: ((Bool) -> Void)?
    private var dragPoint: CGPoint?
    private var eventSource: CGEventSource?
    var dragActive: Bool { dragPoint != nil }
    private(set) var focusClickPoint: CGPoint?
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
        focusClickPoint = nil
        guard AXIsProcessTrusted() else { endSession(); return }
        let kind = data[0]
        if kind == 7 { releaseMouse(); return }
        if kind == 8 { release(); return }
        if kind == 15 { releaseMouse(); return }
        guard let rect = bounds(), !rect.isEmpty else { release(); return }
        func word(_ i: Int) -> UInt16 { (UInt16(data[i]) << 8) | UInt16(data[i + 1]) }
        let dx = Int32(Int16(bitPattern: word(5))), dy = Int32(Int16(bitPattern: word(7)))
        let point: CGPoint
        if kind >= 9 {
            let cursor = CGEvent(source: nil)?.location ?? CGPoint(x: rect.midX, y: rect.midY)
            let base = dragPoint ?? (rect.contains(cursor) ? cursor : CGPoint(x: rect.midX, y: rect.midY))
            let move = kind == 9
            point = CGPoint(x: min(rect.maxX - 1, max(rect.minX, base.x + (move ? CGFloat(dx) : 0))),
                            y: min(rect.maxY - 1, max(rect.minY, base.y + (move ? CGFloat(dy) : 0))))
        } else {
            let x = CGFloat(word(1)) / 65535, y = CGFloat(word(3)) / 65535
            point = CGPoint(x: rect.minX + (rect.width - 1) * x, y: rect.minY + (rect.height - 1) * y)
        }
        if case .window(let window) = source {
            if dragPoint == nil, !hits(window, point: point) { return }
            if dragPoint != nil, NSWorkspace.shared.frontmostApplication?.processIdentifier != dragOwner {
                release()
                return
            }
        }
        switch kind {
        case 1, 10:
            guard dragPoint == nil else { return }
            let now = ProcessInfo.processInfo.systemUptime
            var count: Int64 = 1
            if let previous = lastClick, now - previous.time <= NSEvent.doubleClickInterval,
               hypot(point.x - previous.point.x, point.y - previous.point.y) < 8 { count = 2 }
            lastClick = count == 1 ? (now, point) : nil
            post(.leftMouseDown, at: point, count: count)
            post(.leftMouseUp, at: point, count: count)
            focusClickPoint = point
        case 2, 11, 12:
            guard dragPoint == nil else { return }
            lastClick = nil
            if kind == 12 {
                post(.otherMouseDown, at: point, button: .center)
                post(.otherMouseUp, at: point, button: .center)
            } else {
                post(.rightMouseDown, at: point, button: .right)
                post(.rightMouseUp, at: point, button: .right)
            }
        case 13:
            guard dragPoint == nil else { return }
            lastClick = nil
            for count: Int64 in [1, 2] {
                post(.leftMouseDown, at: point, count: count)
                post(.leftMouseUp, at: point, count: count)
            }
        case 3, 14:
            releaseMouse()
            lastClick = nil
            dragPoint = point
            if case .window(let window) = source { dragOwner = window.owningApplication?.processID }
            post(.leftMouseDown, at: point)
        case 4, 9:
            if dragPoint != nil {
                dragPoint = point
                post(.leftMouseDragged, at: point)
            } else if kind == 9 {
                lastClick = nil
                post(.mouseMoved, at: point)
            }
        case 5:
            guard dragPoint != nil else { return }
            dragPoint = point
            releaseMouse()
        case 6, 16:
            guard dragPoint == nil else { return }
            lastClick = nil
            guard let source = currentEventSource() else { return }
            let scroll = CGEvent(scrollWheelEvent2Source: source, units: .pixel, wheelCount: 2,
                                 wheel1: dy, wheel2: dx, wheel3: 0)
            post(.mouseMoved, at: point)
            scroll?.location = point
            scroll?.flags = eventFlags
            scroll?.post(tap: .cghidEventTap)
        default: break
        }
    }

    private var eventFlags: CGEventFlags {
        var flags: CGEventFlags = []
        for (index, modifier) in Self.modifiers.enumerated() where modifierMask & (1 << index) != 0 {
            flags.insert(modifier.1)
        }
        return flags
    }

    private func attribute(_ element: AXUIElement, _ name: String) -> CFTypeRef? {
        var value: CFTypeRef?
        return AXUIElementCopyAttributeValue(element, name as CFString, &value) == .success ? value : nil
    }

    private func element(_ value: CFTypeRef?) -> AXUIElement? {
        guard let value, CFGetTypeID(value) == AXUIElementGetTypeID() else { return nil }
        return (value as! AXUIElement)
    }

    private func focusedBounds(for owner: pid_t) -> CGRect? {
        let app = AXUIElementCreateApplication(owner)
        AXUIElementSetMessagingTimeout(app, 0.08)
        guard let focused = element(attribute(app, kAXFocusedWindowAttribute)),
              let origin = attribute(focused, kAXPositionAttribute), CFGetTypeID(origin) == AXValueGetTypeID(),
              let dimensions = attribute(focused, kAXSizeAttribute), CFGetTypeID(dimensions) == AXValueGetTypeID()
        else { return nil }
        var point = CGPoint.zero, size = CGSize.zero
        guard AXValueGetValue(origin as! AXValue, .cgPoint, &point),
              AXValueGetValue(dimensions as! AXValue, .cgSize, &size) else { return nil }
        return CGRect(origin: point, size: size)
    }

    private func windowTargetIsFocused(_ window: SCWindow) -> Bool {
        guard let owner = window.owningApplication?.processID,
              NSWorkspace.shared.frontmostApplication?.processIdentifier == owner,
              let expected = bounds(), focusedBounds(for: owner) == expected else { return false }
        return hits(window, point: CGPoint(x: expected.midX, y: expected.midY))
    }

    private func keyboardTarget(text: Bool) -> (pid_t, AXUIElement?)? {
        guard AXIsProcessTrusted(), !IsSecureEventInputEnabled(), let rect = bounds(),
              let front = NSWorkspace.shared.frontmostApplication else { return nil }
        switch source {
        case .window(let window):
            guard windowTargetIsFocused(window) else { return nil }
        case .screen:
            if let focused = focusedBounds(for: front.processIdentifier) {
                guard rect.contains(CGPoint(x: focused.midX, y: focused.midY)) else { return nil }
            } else {
                guard let cursor = CGEvent(source: nil)?.location, rect.contains(cursor) else { return nil }
            }
        case .pattern:
            return nil
        }
        let focused = element(attribute(accessibility, kAXFocusedUIElementAttribute))
        if let focused {
            var owner: pid_t = 0
            guard AXUIElementGetPid(focused, &owner) == .success, owner == front.processIdentifier,
                  attribute(focused, kAXSubroleAttribute) as? String != kAXSecureTextFieldSubrole else { return nil }
        } else if text {
            return nil
        }
        return (front.processIdentifier, focused)
    }

    struct Focus {
        let pid: pid_t
        let window: AXUIElement
        let element: AXUIElement
    }

    private func focusedWindow(_ pid: pid_t) -> AXUIElement? {
        element(attribute(AXUIElementCreateApplication(pid), kAXFocusedWindowAttribute))
    }

    func editFocus(hit point: CGPoint) -> Focus? {
        guard let (pid, focus) = keyboardTarget(text: true), let focus,
              let window = focusedWindow(pid),
              let role = attribute(focus, kAXRoleAttribute) as? String else { return nil }
        var selectable = DarwinBoolean(false)
        let canSelect = AXUIElementIsAttributeSettable(focus, kAXSelectedTextAttribute as CFString, &selectable) == .success
            && selectable.boolValue
        guard [kAXTextFieldRole, kAXTextAreaRole, kAXComboBoxRole].contains(role) || canSelect else { return nil }
        var hit: AXUIElement?
        guard AXUIElementCopyElementAtPosition(accessibility, Float(point.x), Float(point.y), &hit) == .success
        else { return nil }
        for _ in 0..<8 {
            guard let hitElement = hit else { break }
            if CFEqual(hitElement, focus) { return Focus(pid: pid, window: window, element: focus) }
            hit = element(attribute(hitElement, kAXParentAttribute))
        }
        // Chromium and other custom editors sometimes expose a containing hit node.
        // The dispatch still requires the validated edit element's own geometry.
        guard frame(of: focus)?.contains(point) == true else { return nil }
        return Focus(pid: pid, window: window, element: focus)
    }

    private func frame(of element: AXUIElement) -> CGRect? {
        guard let rawPosition = attribute(element, kAXPositionAttribute), CFGetTypeID(rawPosition) == AXValueGetTypeID(),
              let rawSize = attribute(element, kAXSizeAttribute), CFGetTypeID(rawSize) == AXValueGetTypeID() else { return nil }
        var position = CGPoint.zero
        var size = CGSize.zero
        guard AXValueGetValue(rawPosition as! AXValue, .cgPoint, &position),
              AXValueGetValue(rawSize as! AXValue, .cgSize, &size), size.width > 0, size.height > 0
        else { return nil }
        return CGRect(origin: position, size: size)
    }

    func validFocus(_ expected: Focus) -> Bool {
        guard let (pid, focus) = keyboardTarget(text: true), pid == expected.pid,
              let focus, CFEqual(focus, expected.element),
              let window = focusedWindow(pid), CFEqual(window, expected.window) else { return false }
        return true
    }

    func focusGeometry(_ focus: Focus) -> [UInt16] {
        guard let bounds = bounds(), !bounds.isEmpty,
              let selected = attribute(focus.element, kAXSelectedTextRangeAttribute),
              CFGetTypeID(selected) == AXValueGetTypeID() else { return [0,0,0,0] }
        var range = CFRange()
        guard AXValueGetValue(selected as! AXValue, .cfRange, &range), range.location >= 0 else { return [0,0,0,0] }
        range.length = 0
        guard let value = AXValueCreate(.cfRange,&range) else { return [0,0,0,0] }
        var raw: CFTypeRef?
        guard AXUIElementCopyParameterizedAttributeValue(focus.element,
                kAXBoundsForRangeParameterizedAttribute as CFString,value,&raw) == .success,
              let raw, CFGetTypeID(raw) == AXValueGetTypeID() else { return [0,0,0,0] }
        var caret = CGRect.zero
        guard AXValueGetValue(raw as! AXValue,.cgRect,&caret), caret.height > 0 else { return [0,0,0,0] }
        caret.size.width = max(1,caret.width)
        let clipped = bounds.intersection(caret)
        guard !clipped.isEmpty else { return [0,0,0,0] }
        let normalized = [(clipped.minX-bounds.minX)/bounds.width, (clipped.minY-bounds.minY)/bounds.height,
                          clipped.width/bounds.width, clipped.height/bounds.height]
        return normalized.map { UInt16(max(0,min(65535,($0*65535).rounded()))) }
    }

    func receiveEditKey(_ data: Data, focus: Focus) -> UInt8 {
        guard data.count == 3, data[0] == 2, Self.keys.contains(data[1]), data[2] <= 15,
              validFocus(focus) else { return 2 }
        guard keyEvent(CGKeyCode(data[1]), down: true, target: focus.pid, flags: data[2]) else { return 2 }
        return keyEvent(CGKeyCode(data[1]), down: false, target: focus.pid, flags: data[2]) ? 0 : 3
    }

    var clipboardAllowed: Bool { keyboardTarget(text: false) != nil }

    func receiveKey(_ data: Data) {
        let action = data[0], code = data[1], flags = data[2]
        guard ((action == 0 || action == 1) && code < 4 && flags == 0) ||
            (action == 2 && Self.keys.contains(code) && flags <= 15) else { return }
        guard let (pid, _) = keyboardTarget(text: false) else { release(); return }
        if let keyOwner, keyOwner != pid { setModifiers(0) }
        keyOwner = pid
        if action < 2 {
            let bit: UInt8 = 1 << code
            setModifiers(action == 1 ? modifierMask | bit : modifierMask & ~bit)
        } else {
            setModifiers(flags)
            keyEvent(CGKeyCode(code), down: true)
            keyEvent(CGKeyCode(code), down: false)
            setModifiers(0)
        }
        if modifierMask == 0 { keyOwner = nil }
    }

    private func setModifiers(_ next: UInt8) {
        for (index, modifier) in Self.modifiers.enumerated() {
            let bit: UInt8 = 1 << index
            if (modifierMask ^ next) & bit == 0 { continue }
            modifierMask ^= bit
            if AXIsProcessTrusted() { keyEvent(modifier.0, down: next & bit != 0, modifier: true) }
        }
    }

    @discardableResult
    private func keyEvent(_ code: CGKeyCode, down: Bool, modifier: Bool = false,
                          text: [UInt16]? = nil, target: pid_t? = nil, flags: UInt8? = nil) -> Bool {
        guard let source = currentEventSource(),
              let event = CGEvent(keyboardEventSource: source, virtualKey: code, keyDown: down) else { return false }
        if let flags {
            event.flags = Self.modifiers.enumerated().reduce(into: CGEventFlags()) { result, modifier in
                if flags & (1 << modifier.offset) != 0 { result.insert(modifier.element.1) }
            }
        } else { event.flags = eventFlags }
        if modifier { event.type = .flagsChanged }
        if let text {
            text.withUnsafeBufferPointer {
                event.keyboardSetUnicodeString(stringLength: $0.count, unicodeString: $0.baseAddress)
            }
        }
        if let target { event.postToPid(target) }
        else { event.post(tap: .cghidEventTap) }
        return true
    }

    func receiveText(_ text: String, on queue: DispatchQueue, bound: Focus? = nil, completion: @escaping (Bool) -> Void) {
        guard bound.map(validFocus) != false, textCompletion == nil, let (pid, focus) = keyboardTarget(text: true), let focus else {
            completion(false)
            return
        }
        let allowed = text.unicodeScalars.allSatisfy { scalar in
            scalar.value == 9 || scalar.value == 10 || scalar.value == 13
              || !CharacterSet.controlCharacters.contains(scalar) || scalar.value >= 0x2000
        }
        guard allowed else { completion(false); return }
        textCompletion = completion
        setModifiers(0)
        keyOwner = nil
        sendTextBatch(text[...], target: pid, focus: focus, bound: bound, on: queue)
    }

    private func separatorKey(_ character: Character) -> CGKeyCode? {
        switch character {
        case "\t": return 48
        case "\n", "\r", "\r\n": return 36
        default: return nil
        }
    }

    private func sendTextBatch(_ remaining: Substring, target: pid_t, focus: AXUIElement, bound: Focus?, on queue: DispatchQueue) {
        textWork = nil
        guard bound.map(validFocus) != false, let (pid, current) = keyboardTarget(text: true), pid == target,
              let current, CFEqual(focus, current) else { finishText(false); return }
        var index = remaining.startIndex
        for _ in 0..<(bound == nil ? 12 : 4) {
            if index == remaining.endIndex { finishText(true); return }
            let character = remaining[index]
            if let code = separatorKey(character) {
                keyEvent(code, down: true, target: target)
                keyEvent(code, down: false, target: target)
                remaining.formIndex(after: &index)
                // A return or tab can shift focus. Verify before sending further text.
                break
            }
            var units = Array(String(character).utf16)
            remaining.formIndex(after: &index)
            while index < remaining.endIndex {
                let next = remaining[index]
                if separatorKey(next) != nil { break }
                let encoded = String(next).utf16
                if units.count + encoded.count > 16 { break }
                units.append(contentsOf: encoded)
                remaining.formIndex(after: &index)
            }
            guard keyEvent(0, down: true, text: units, target: target),
                  keyEvent(0, down: false, text: units, target: target) else { finishText(false); return }
        }
        guard index != remaining.endIndex else { finishText(true); return }
        let rest = remaining[index...]
        let next = DispatchWorkItem { [weak self] in self?.sendTextBatch(rest, target: target, focus: focus, bound: bound, on: queue) }
        textWork = next
        queue.asyncAfter(deadline: .now() + .milliseconds(20), execute: next)
    }

    func checkWindowFocus() {
        guard case .window(let window) = source else { return }
        if modifierMask != 0, !windowTargetIsFocused(window) {
            release()
            return
        }
        if let owner = dragOwner {
            guard let expected = bounds(), NSWorkspace.shared.frontmostApplication?.processIdentifier == owner else {
                release()
                return
            }
            // Quartz already routed the press to this window. During a drag,
            // the pointer and the window can move without changing that target.
            if let focused = focusedBounds(for: owner), focused != expected { release() }
        }
    }

    func focusChanged(to pid: pid_t) {
        if let keyOwner, keyOwner != pid { release() }
        if let dragOwner, dragOwner != pid { release() }
    }

    private func bounds() -> CGRect? {
        switch source {
        case .screen(let display):
            return CGDisplayIsActive(display.displayID) == 0 ? nil : CGDisplayBounds(display.displayID)
        case .window(let window):
            guard let bounds = CastSource.windowBounds(window.windowID, owner: window.owningApplication?.processID),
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

    private func releaseMouse() {
        if let point = dragPoint, AXIsProcessTrusted() { post(.leftMouseUp, at: point) }
        dragPoint = nil
        dragOwner = nil
        lastClick = nil
    }

    private func finishText(_ sent: Bool) {
        textWork?.cancel()
        textWork = nil
        let completion = textCompletion
        textCompletion = nil
        completion?(sent)
    }

    func release() {
        finishText(false)
        releaseMouse()
        setModifiers(0)
        keyOwner = nil
    }

    func endSession() {
        textCompletion = nil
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
        event?.flags = eventFlags
        event?.setIntegerValueField(.mouseEventClickState, value: count)
        event?.post(tap: .cghidEventTap)
    }
}
