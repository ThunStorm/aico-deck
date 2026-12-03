import AppKit
import CoreGraphics

func report(_ line: String) {
    print(line)
    fflush(stdout)
}

if CommandLine.arguments.dropFirst().contains("--state") {
    var ids = [CGDirectDisplayID](repeating: 0, count: 32)
    var count: UInt32 = 0
    if CGGetOnlineDisplayList(UInt32(ids.count), &ids, &count) != .success { exit(2) }
    for id in ids.prefix(Int(count)) {
        report("display \(id) main=\(CGDisplayIsMain(id)) active=\(CGDisplayIsActive(id)) mirror=\(CGDisplayIsInMirrorSet(id)) bounds=\(CGDisplayBounds(id))")
    }
    report("mouse_left=\(CGEventSource.buttonState(.combinedSessionState, button: .left)) flags=\(CGEventSource.flagsState(.combinedSessionState).rawValue)")
    exit(0)
}

final class EventPad: NSView {
    override func draw(_ rect: NSRect) {
        NSColor.controlBackgroundColor.setFill()
        rect.fill()
        ("点按、拖拽、右击和滚动在此取证" as NSString).draw(at: NSPoint(x: 24, y: 42),
            withAttributes: [.font: NSFont.systemFont(ofSize: 23), .foregroundColor: NSColor.labelColor])
    }

    override func mouseDown(with event: NSEvent) { report("PAD_DOWN clicks=\(event.clickCount)") }
    override func mouseUp(with event: NSEvent) { report("PAD_UP") }
    override func mouseDragged(with event: NSEvent) { report("PAD_DRAG") }
    override func rightMouseDown(with event: NSEvent) { report("PAD_RIGHT") }
    override func otherMouseDown(with event: NSEvent) { report("PAD_OTHER button=\(event.buttonNumber)") }
    override func scrollWheel(with event: NSEvent) { report("PAD_SCROLL") }
}

let app = NSApplication.shared
app.setActivationPolicy(.regular)
let window = NSWindow(contentRect: NSRect(x: 160, y: 160, width: 740, height: 460),
                      styleMask: [.titled, .closable, .resizable, .miniaturizable],
                      backing: .buffered, defer: false)
window.title = "Aico Deck 现场验收 · 键鼠与窗口"
let scroll = NSTextView.scrollableTextView()
let editor = scroll.documentView as! NSTextView
editor.font = NSFont.systemFont(ofSize: 21)
editor.string = "选中这句话，验证拖拽、复制和粘贴。\n下一行输入简体中文、English、🎵 和 e\u{0301}。\n\n"
    + (1...40).map { "第 \($0) 行 · 滚动检查" }.joined(separator: "\n")
let pad = EventPad()
pad.heightAnchor.constraint(equalToConstant: 110).isActive = true
let content = NSStackView(views: [pad, scroll])
content.orientation = .vertical
content.alignment = .width
content.spacing = 0
window.contentView = content
window.makeKeyAndOrderFront(nil)
window.makeFirstResponder(editor)
app.activate(ignoringOtherApps: true)
let mask: NSEvent.EventTypeMask = [.leftMouseDown, .leftMouseUp, .leftMouseDragged, .rightMouseDown,
    .otherMouseDown, .scrollWheel, .keyDown, .keyUp, .flagsChanged]
let monitor = NSEvent.addLocalMonitorForEvents(matching: mask) { event in
    guard event.window === window else { return event }
    switch event.type {
    case .leftMouseDown: report("DOWN clicks=\(event.clickCount)")
    case .leftMouseUp: report("UP")
    case .leftMouseDragged: report("DRAG")
    case .rightMouseDown: report("RIGHT")
    case .otherMouseDown: report("OTHER button=\(event.buttonNumber)")
    case .scrollWheel: report("SCROLL")
    case .keyDown: report("KEY_DOWN")
    case .keyUp: report("KEY_UP")
    case .flagsChanged: report("MODIFIERS \(event.modifierFlags.rawValue)")
    default: break
    }
    return event
}
let notifications = [NSWindow.didMoveNotification, NSWindow.didResizeNotification,
    NSWindow.didMiniaturizeNotification, NSWindow.didDeminiaturizeNotification,
    NSWindow.willCloseNotification].map { name in
        NotificationCenter.default.addObserver(forName: name, object: window, queue: .main) { event in
            report("\(event.name.rawValue) frame=\(window.frame)")
            if event.name == NSWindow.willCloseNotification { app.terminate(nil) }
        }
    }
report("READY")
withExtendedLifetime((window, monitor, notifications)) { app.run() }
