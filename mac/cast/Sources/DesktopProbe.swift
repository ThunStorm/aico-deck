#if CAST_QA
import AppKit

final class DesktopProbe: NSView {
    private var loggedDrag = false

    override func draw(_ dirtyRect: NSRect) {
        NSColor(calibratedRed: 0.12, green: 0.25, blue: 0.35, alpha: 1).setFill()
        bounds.fill()
        NSColor.systemOrange.setFill()
        NSRect(x: bounds.midX - 170, y: bounds.midY - 105, width: 340, height: 210).fill()
        let label: NSString = "VIBE USB DESKTOP TEST"
        label.draw(at: NSPoint(x: bounds.midX - 150, y: bounds.midY + 50),
                   withAttributes: [.font: NSFont.boldSystemFont(ofSize: 21), .foregroundColor: NSColor.black])
    }

    override func acceptsFirstMouse(for event: NSEvent?) -> Bool { true }

    override func mouseDown(with event: NSEvent) {
        loggedDrag = false
        record("DOWN \(event.clickCount)", event)
    }

    override func mouseDragged(with event: NSEvent) {
        if !loggedDrag { record("DRAG", event) }
        loggedDrag = true
    }

    override func mouseUp(with event: NSEvent) { record("UP", event) }
    override func rightMouseDown(with event: NSEvent) { record("RIGHT", event) }
    override func scrollWheel(with event: NSEvent) { record("SCROLL", event) }

    private func record(_ operation: String, _ event: NSEvent) {
        let point = event.locationInWindow
        print("DESKTOP_EVENT \(operation) \(Int(point.x)) \(Int(point.y))")
        fflush(stdout)
    }

    static func on(_ screen: NSScreen, fullSize: Bool = true) -> NSWindow {
        let frame = fullSize ? screen.frame : CGRect(x: screen.frame.midX - 330, y: screen.frame.midY - 205,
                                                     width: 660, height: 410)
        let window = NSWindow(contentRect: frame, styleMask: .borderless, backing: .buffered,
                              defer: false, screen: screen)
        window.setFrame(frame, display: false)
        window.level = .normal
        window.title = "Aico Deck QA Source"
        window.contentView = DesktopProbe(frame: CGRect(origin: .zero, size: frame.size))
        NSApp.activate(ignoringOtherApps: true)
        window.orderFrontRegardless()
        return window
    }
}
#endif
