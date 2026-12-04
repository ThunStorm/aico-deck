import AppKit
import ApplicationServices
import Foundation

func attribute(_ element: AXUIElement, _ name: String) -> CFTypeRef? {
    var value: CFTypeRef?
    guard AXUIElementCopyAttributeValue(element, name as CFString, &value) == .success else { return nil }
    return value
}
func children(_ element: AXUIElement) -> [AXUIElement] {
    attribute(element, kAXChildrenAttribute) as? [AXUIElement] ?? []
}
func find(_ nodes: [AXUIElement], depth: Int = 0, matching: (AXUIElement) -> Bool) -> AXUIElement? {
    guard depth <= 7 else { return nil }
    if let item=nodes.first(where: matching) { return item }
    for node in nodes {
        if let item=find(children(node),depth:depth+1,matching:matching) { return item }
    }
    return nil
}
func wait(_ block: () -> AXUIElement?) -> AXUIElement? {
    for _ in 0..<50 { if let value=block(){return value};Thread.sleep(forTimeInterval:0.1) }
    return nil
}
func press(_ element: AXUIElement) -> Bool {
    let code=AXUIElementPerformAction(element,kAXPressAction as CFString)
    return code == .success || code == .cannotComplete
}
func role(_ element: AXUIElement)->String? {attribute(element,kAXRoleAttribute) as? String}
func title(_ element: AXUIElement)->String? {attribute(element,kAXTitleAttribute) as? String}

guard CommandLine.arguments.count == 2,
      let pid=NSRunningApplication.runningApplications(withBundleIdentifier:"local.aicodeck.mac.cast").first?.processIdentifier else{exit(2)}
let app=AXUIElementCreateApplication(pid)
func windows()->[AXUIElement]{attribute(app,kAXWindowsAttribute) as? [AXUIElement] ?? []}
guard let popup=wait({find(windows()){role($0)==kAXPopUpButtonRole}}),press(popup) else{fputs("Source popup not found\n",stderr);exit(3)}
guard let item=wait({find(children(popup)){role($0)==kAXMenuItemRole && (title($0)?.contains(CommandLine.arguments[1]) ?? false)}}),press(item) else{fputs("Requested test source not found\n",stderr);exit(4)}
guard let start=wait({find(windows()){role($0)==kAXButtonRole && title($0)=="开始"}}),press(start) else{fputs("Source confirmation not found\n",stderr);exit(5)}
print("Selected isolated test window")
