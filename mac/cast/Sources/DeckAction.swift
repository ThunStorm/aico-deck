import AppKit
import ApplicationServices
import Carbon
import ScreenCaptureKit

enum DeckAction {
    case launch(String), locate(String), shortcut(String, UInt8, UInt8), volume(Bool)
    case cast(String, Bool, CastQuality, Data)

    init?(_ data: Data) {
        guard let code = data.first else { return nil }
        if code == 4 {
            guard data.count == 2, data[1] <= 1 else { return nil }
            self = .volume(data[1] == 1)
            return
        }
        guard (1...3).contains(code) || code == 5 else { return nil }
        let offset = code == 3 ? 3 : code == 5 ? 35 : 1
        guard data.count > offset, data.count - offset <= 113,
              let bundle = String(data: data.dropFirst(offset), encoding: .utf8),
              bundle.range(of: #"^[A-Za-z0-9-]+(?:\.[A-Za-z0-9-]+)+$"#, options: .regularExpression)
                  == bundle.startIndex..<bundle.endIndex else { return nil }
        switch code {
        case 1: self = .launch(bundle)
        case 2: self = .locate(bundle)
        case 3:
            guard CastInput.keys.contains(data[1]), data[2] < 16 else { return nil }
            self = .shortcut(bundle, data[1], data[2])
        default:
            let nonce = Data(data[3..<35])
            guard data[1] <= 1, let quality = CastQuality(rawValue: data[2]),
                  nonce.allSatisfy({ (48...57).contains($0) || (97...102).contains($0) }) else { return nil }
            self = .cast(bundle, data[1] == 1, quality, nonce)
        }
    }

    @MainActor static func launch(_ bundle: String) async -> NSRunningApplication? {
        guard let url = NSWorkspace.shared.urlForApplication(withBundleIdentifier: bundle),
              Bundle(url: url)?.bundleIdentifier == bundle else { return nil }
        let options = NSWorkspace.OpenConfiguration()
        options.activates = true
        guard let app = try? await NSWorkspace.shared.openApplication(at: url, configuration: options),
              app.bundleIdentifier == bundle else { return nil }
        return app
    }

    @MainActor static func locate(_ bundle: String) -> Bool {
        for app in NSRunningApplication.runningApplications(withBundleIdentifier: bundle) {
            let element = AXUIElementCreateApplication(app.processIdentifier)
            AXUIElementSetMessagingTimeout(element, 0.15)
            guard let window = MacCastActions.attribute(element, kAXMainWindowAttribute)
                    ?? MacCastActions.attribute(element, kAXFocusedWindowAttribute),
                  CFGetTypeID(window) == AXUIElementGetTypeID() else { continue }
            let target = window as! AXUIElement
            guard AXUIElementPerformAction(target, kAXRaiseAction as CFString) == .success else { continue }
            return NSWorkspace.shared.frontmostApplication?.processIdentifier == app.processIdentifier || app.activate()
        }
        return false
    }

    @MainActor static func shortcut(_ bundle: String, key: UInt8, modifiers: UInt8) -> Bool {
        guard !IsSecureEventInputEnabled(), let app = NSWorkspace.shared.frontmostApplication,
              app.bundleIdentifier == bundle else { return false }
        let element = AXUIElementCreateApplication(app.processIdentifier)
        AXUIElementSetMessagingTimeout(element, 0.15)
        guard let focused = MacCastActions.attribute(element, kAXFocusedUIElementAttribute),
              CFGetTypeID(focused) == AXUIElementGetTypeID(),
              MacCastActions.attribute(focused as! AXUIElement, kAXSubroleAttribute) as? String != "AXSecureTextField",
              NSWorkspace.shared.frontmostApplication?.processIdentifier == app.processIdentifier else { return false }
        var flags = CGEventFlags()
        for (index, modifier) in CastInput.modifiers.enumerated() where modifiers & (1 << index) != 0 {
            flags.insert(modifier.1)
        }
        return MacCastActions.shortcut(CGKeyCode(key), flags: flags, target: app.processIdentifier)
    }

    @MainActor static func source(_ content: SCShareableContent, app: NSRunningApplication,
                                  display: Bool, excluding virtual: CGDirectDisplayID?) -> CastSource? {
        guard let window = content.windows.first(where: {
            $0.isOnScreen && $0.windowLayer == 0 && $0.frame.width > 1 && $0.frame.height > 1 &&
            $0.owningApplication?.processID == app.processIdentifier
        }) else { return nil }
        if !display { return .window(window) }
        let center = CGPoint(x: window.frame.midX, y: window.frame.midY)
        return content.displays.first(where: {
            $0.displayID != virtual && $0.frame.contains(center)
        }).map(CastSource.screen)
    }
}
