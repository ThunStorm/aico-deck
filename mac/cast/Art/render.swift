import CoreGraphics
import Foundation
import ImageIO
import UniformTypeIdentifiers

let colorSpace = CGColorSpace(name: CGColorSpace.sRGB)!
func color(_ value: UInt32, alpha: CGFloat = 1) -> CGColor {
    CGColor(srgbRed: CGFloat((value >> 16) & 255)/255, green: CGFloat((value >> 8) & 255)/255,
            blue: CGFloat(value & 255)/255, alpha: alpha)
}

func render(size: Int, template: Bool) -> CGImage {
    let context = CGContext(data: nil, width: size, height: size, bitsPerComponent: 8, bytesPerRow: 0,
                            space: colorSpace, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
    context.translateBy(x: 0, y: CGFloat(size))
    context.scaleBy(x: CGFloat(size)/100, y: -CGFloat(size)/100)
    if !template {
        let stops = [color(0x674077), color(0x39396e), color(0x284f85)] as CFArray
        let base = CGGradient(colorsSpace: colorSpace, colors: stops, locations: [0,0.56,1])!
        let boundary = CGPath(roundedRect: CGRect(x: 1, y: 1, width: 98, height: 98),
                              cornerWidth: 22, cornerHeight: 22, transform: nil)
        context.addPath(boundary)
        context.clip()
        context.drawLinearGradient(base, start: CGPoint(x: 15, y: 0), end: CGPoint(x: 85, y: 100),
                                   options: [.drawsBeforeStartLocation, .drawsAfterEndLocation])
        let accent = CGGradient(colorsSpace: colorSpace,
                                colors: [color(0xa44365), color(0xa44365, alpha: 0)] as CFArray,
                                locations: [0,1])!
        let center = CGPoint(x: 100, y: 8)
        context.drawRadialGradient(accent, startCenter: center, startRadius: 0, endCenter: center,
                                   endRadius: 74, options: [])
    }

    let ink = template ? color(0x000000) : color(0xfff4ea)
    context.setStrokeColor(ink)
    context.setFillColor(ink)
    context.setLineWidth(template ? 8 : 6)
    context.setLineCap(.round)
    context.setLineJoin(.round)
    let top: CGFloat = template ? 11 : 15
    let left: CGFloat = template ? 9 : 12
    let bottom: CGFloat = template ? 72 : 70
    context.move(to: CGPoint(x: 68, y: top))
    context.addLine(to: CGPoint(x: left, y: top))
    context.addLine(to: CGPoint(x: left, y: bottom))
    context.addLine(to: CGPoint(x: template ? 17 : 19, y: bottom))
    context.strokePath()

    let front = template ? CGRect(x: 28, y: 30, width: 67, height: 61) : CGRect(x: 29, y: 32, width: 64, height: 55)
    let surface = CGMutablePath()
    surface.addPath(CGPath(roundedRect: front, cornerWidth: 3, cornerHeight: 3, transform: nil))
    func cut(_ points: [CGPoint]) {
        surface.addLines(between: points)
        surface.closeSubpath()
    }
    if template {
        cut([CGPoint(x: front.midX, y: front.midY-15), CGPoint(x: front.midX-15, y: front.midY+15),
             CGPoint(x: front.midX+15, y: front.midY+15)])
    } else {
        cut([CGPoint(x: 55.5, y: 42), CGPoint(x: 39, y: 77), CGPoint(x: 72, y: 77)])
        cut([CGPoint(x: 60.5, y: 42), CGPoint(x: 66.5, y: 42), CGPoint(x: 83, y: 77), CGPoint(x: 77, y: 77)])
    }
    context.addPath(surface)
    context.drawPath(using: .eoFill)
    return context.makeImage()!
}

func save(_ image: CGImage, to path: URL) throws {
    guard let output = CGImageDestinationCreateWithURL(path as CFURL, UTType.png.identifier as CFString, 1, nil) else {
        throw CocoaError(.fileWriteUnknown)
    }
    CGImageDestinationAddImage(output, image, nil)
    guard CGImageDestinationFinalize(output) else { throw CocoaError(.fileWriteUnknown) }
}

let root = URL(fileURLWithPath: CommandLine.arguments[1], isDirectory: true)
let set = root.appendingPathComponent("CastIcon.iconset")
try FileManager.default.createDirectory(at: set, withIntermediateDirectories: true)
for size in [16,32,128,256,512] {
    try save(render(size: size, template: false), to: set.appendingPathComponent("icon_\(size)x\(size).png"))
    try save(render(size: size*2, template: false), to: set.appendingPathComponent("icon_\(size)x\(size)@2x.png"))
}
try save(render(size: 36, template: true), to: root.appendingPathComponent("MenuTemplate@2x.png"))
try save(render(size: 18, template: true), to: root.appendingPathComponent("MenuTemplate.png"))
