import Foundation
import AppKit
import CoreGraphics

// MARK: - Pixel-Exact Bitmap Creation for Google Play Specifications

func createBitmap(width: Int, height: Int) -> (CGContext, NSBitmapImageRep)? {
    guard let rep = NSBitmapImageRep(
        bitmapDataPlanes: nil,
        pixelsWide: width,
        pixelsHigh: height,
        bitsPerSample: 8,
        samplesPerPixel: 4,
        hasAlpha: true,
        isPlanar: false,
        colorSpaceName: .deviceRGB,
        bytesPerRow: width * 4,
        bitsPerPixel: 32
    ) else { return nil }

    guard let nsContext = NSGraphicsContext(bitmapImageRep: rep) else { return nil }
    let ctx = nsContext.cgContext
    return (ctx, rep)
}

func savePNG(rep: NSBitmapImageRep, path: String) {
    guard let pngData = rep.representation(using: .png, properties: [:]) else {
        print("❌ Failed to encode PNG for \(path)")
        return
    }
    let url = URL(fileURLWithPath: path)
    try? FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
    try? pngData.write(to: url)
    print("✅ Saved (\(rep.pixelsWide)x\(rep.pixelsHigh) px): \(path)")
}

func hexColor(_ hex: UInt32, alpha: CGFloat = 1.0) -> NSColor {
    let r = CGFloat((hex >> 16) & 0xFF) / 255.0
    let g = CGFloat((hex >> 8) & 0xFF) / 255.0
    let b = CGFloat(hex & 0xFF) / 255.0
    return NSColor(calibratedRed: r, green: g, blue: b, alpha: alpha)
}

// MARK: - Icon Drawing (Exact 512x512)

func drawIcon(ctx: CGContext, size: CGFloat) {
    let scale = size / 108.0
    let colorSpace = CGColorSpaceCreateDeviceRGB()

    // 1. Background gradient (Prism Dark Sky)
    let bgColors = [
        hexColor(0x0F172A).cgColor,
        hexColor(0x1E1B4B).cgColor,
        hexColor(0x020617).cgColor
    ] as CFArray
    if let bgGradient = CGGradient(colorsSpace: colorSpace, colors: bgColors, locations: [0.0, 0.5, 1.0]) {
        ctx.drawLinearGradient(bgGradient, start: CGPoint(x: 0, y: size), end: CGPoint(x: size, y: 0), options: [])
    }

    // 2. Ambient radial glow
    let glowColors = [
        hexColor(0x38BDF8, alpha: 0.50).cgColor,
        hexColor(0x6366F1, alpha: 0.20).cgColor,
        hexColor(0x000000, alpha: 0.0).cgColor
    ] as CFArray
    if let glowGradient = CGGradient(colorsSpace: colorSpace, colors: glowColors, locations: [0.0, 0.6, 1.0]) {
        let center = CGPoint(x: 54 * scale, y: (108 - 48) * scale)
        ctx.drawRadialGradient(glowGradient, startCenter: center, startRadius: 0, endCenter: center, endRadius: 48 * scale, options: [])
    }

    // Transform coordinate for document
    ctx.saveGState()
    ctx.scaleBy(x: scale, y: scale)
    ctx.translateBy(x: 0, y: 108)
    ctx.scaleBy(x: 1.0, y: -1.0)

    // Document shadow
    let docShadowPath = CGMutablePath()
    docShadowPath.move(to: CGPoint(x: 39, y: 30))
    docShadowPath.addLine(to: CGPoint(x: 60, y: 30))
    docShadowPath.addLine(to: CGPoint(x: 73, y: 43))
    docShadowPath.addLine(to: CGPoint(x: 73, y: 78))
    docShadowPath.addArc(tangent1End: CGPoint(x: 73, y: 82), tangent2End: CGPoint(x: 69, y: 82), radius: 4)
    docShadowPath.addLine(to: CGPoint(x: 39, y: 82))
    docShadowPath.addArc(tangent1End: CGPoint(x: 35, y: 82), tangent2End: CGPoint(x: 35, y: 78), radius: 4)
    docShadowPath.addLine(to: CGPoint(x: 35, y: 34))
    docShadowPath.addArc(tangent1End: CGPoint(x: 35, y: 30), tangent2End: CGPoint(x: 39, y: 30), radius: 4)
    docShadowPath.closeSubpath()
    ctx.setFillColor(hexColor(0x000000, alpha: 0.35).cgColor)
    ctx.addPath(docShadowPath)
    ctx.fillPath()

    // Main Document Sheet
    let docPath = CGMutablePath()
    docPath.move(to: CGPoint(x: 39, y: 28))
    docPath.addLine(to: CGPoint(x: 60, y: 28))
    docPath.addLine(to: CGPoint(x: 73, y: 41))
    docPath.addLine(to: CGPoint(x: 73, y: 76))
    docPath.addArc(tangent1End: CGPoint(x: 73, y: 80), tangent2End: CGPoint(x: 69, y: 80), radius: 4)
    docPath.addLine(to: CGPoint(x: 39, y: 80))
    docPath.addArc(tangent1End: CGPoint(x: 35, y: 80), tangent2End: CGPoint(x: 35, y: 76), radius: 4)
    docPath.addLine(to: CGPoint(x: 35, y: 32))
    docPath.addArc(tangent1End: CGPoint(x: 35, y: 28), tangent2End: CGPoint(x: 39, y: 28), radius: 4)
    docPath.closeSubpath()

    ctx.saveGState()
    ctx.addPath(docPath)
    ctx.clip()
    let sheetColors = [
        hexColor(0xFFFFFF).cgColor,
        hexColor(0xF8FAFC).cgColor,
        hexColor(0xE2E8F0).cgColor
    ] as CFArray
    if let sheetGrad = CGGradient(colorsSpace: colorSpace, colors: sheetColors, locations: [0.0, 0.7, 1.0]) {
        ctx.drawLinearGradient(sheetGrad, start: CGPoint(x: 35, y: 28), end: CGPoint(x: 73, y: 80), options: [])
    }
    ctx.restoreGState()

    // Document Data Lines
    ctx.setFillColor(hexColor(0x94A3B8).cgColor)
    let line1 = CGPath(roundedRect: CGRect(x: 41, y: 35, width: 12, height: 3), cornerWidth: 1.5, cornerHeight: 1.5, transform: nil)
    ctx.addPath(line1)
    ctx.fillPath()

    ctx.setFillColor(hexColor(0xCBD5E1).cgColor)
    let line2 = CGPath(roundedRect: CGRect(x: 41, y: 43, width: 9, height: 2.5), cornerWidth: 1.25, cornerHeight: 1.25, transform: nil)
    ctx.addPath(line2)
    ctx.fillPath()

    let line3 = CGPath(roundedRect: CGRect(x: 41, y: 49, width: 14, height: 2.5), cornerWidth: 1.25, cornerHeight: 1.25, transform: nil)
    ctx.addPath(line3)
    ctx.fillPath()

    // Folded Dog-Ear Corner
    let earPath = CGMutablePath()
    earPath.move(to: CGPoint(x: 59, y: 28))
    earPath.addLine(to: CGPoint(x: 59, y: 38))
    earPath.addArc(tangent1End: CGPoint(x: 59, y: 41), tangent2End: CGPoint(x: 62, y: 41), radius: 3)
    earPath.addLine(to: CGPoint(x: 73, y: 41))
    earPath.closeSubpath()

    ctx.saveGState()
    ctx.addPath(earPath)
    ctx.clip()
    let earColors = [hexColor(0x38BDF8).cgColor, hexColor(0x2563EB).cgColor] as CFArray
    if let earGrad = CGGradient(colorsSpace: colorSpace, colors: earColors, locations: [0.0, 1.0]) {
        ctx.drawLinearGradient(earGrad, start: CGPoint(x: 59, y: 28), end: CGPoint(x: 73, y: 41), options: [])
    }
    ctx.restoreGState()

    // Inspection Lens Outer Ring
    ctx.saveGState()
    let lensCenter = CGPoint(x: 57, y: 62)
    let lensRadius: CGFloat = 12
    let lensRect = CGRect(x: lensCenter.x - lensRadius, y: lensCenter.y - lensRadius, width: lensRadius * 2, height: lensRadius * 2)

    // Lens Glass Tint Fill
    ctx.setFillColor(hexColor(0x0EA5E9, alpha: 0.15).cgColor)
    ctx.fillEllipse(in: lensRect.insetBy(dx: 1.5, dy: 1.5))

    // Lens Ring Stroke
    ctx.setLineWidth(3.0)
    let ringColors = [
        hexColor(0x06B6D4).cgColor,
        hexColor(0x3B82F6).cgColor,
        hexColor(0x8B5CF6).cgColor
    ] as CFArray
    if let ringGrad = CGGradient(colorsSpace: colorSpace, colors: ringColors, locations: [0.0, 0.5, 1.0]) {
        ctx.addEllipse(in: lensRect)
        ctx.replacePathWithStrokedPath()
        ctx.clip()
        ctx.drawLinearGradient(ringGrad, start: CGPoint(x: 45, y: 50), end: CGPoint(x: 69, y: 74), options: [])
    }
    ctx.restoreGState()

    // Lens Handle
    ctx.saveGState()
    ctx.setLineWidth(3.2)
    ctx.setLineCap(.round)
    ctx.setStrokeColor(hexColor(0x6366F1).cgColor)
    ctx.move(to: CGPoint(x: 66, y: 71))
    ctx.addLine(to: CGPoint(x: 71, y: 76))
    ctx.strokePath()
    ctx.restoreGState()

    // Inner Brackets { • } inside Lens
    ctx.saveGState()
    ctx.setLineWidth(1.8)
    ctx.setLineCap(.round)
    ctx.setLineJoin(.round)
    ctx.setStrokeColor(hexColor(0x38BDF8).cgColor)

    let lb = CGMutablePath()
    lb.move(to: CGPoint(x: 54, y: 56))
    lb.addCurve(to: CGPoint(x: 51, y: 59.5), control1: CGPoint(x: 51.5, y: 56), control2: CGPoint(x: 51, y: 58))
    lb.addCurve(to: CGPoint(x: 48.5, y: 62), control1: CGPoint(x: 51, y: 61), control2: CGPoint(x: 49.5, y: 62))
    lb.addCurve(to: CGPoint(x: 51, y: 64.5), control1: CGPoint(x: 49.5, y: 62), control2: CGPoint(x: 51, y: 63))
    lb.addCurve(to: CGPoint(x: 54, y: 68), control1: CGPoint(x: 51, y: 66), control2: CGPoint(x: 51.5, y: 68))
    ctx.addPath(lb)
    ctx.strokePath()

    let rb = CGMutablePath()
    rb.move(to: CGPoint(x: 60, y: 56))
    rb.addCurve(to: CGPoint(x: 63, y: 59.5), control1: CGPoint(x: 62.5, y: 56), control2: CGPoint(x: 63, y: 58))
    rb.addCurve(to: CGPoint(x: 65.5, y: 62), control1: CGPoint(x: 63, y: 61), control2: CGPoint(x: 64.5, y: 62))
    rb.addCurve(to: CGPoint(x: 63, y: 64.5), control1: CGPoint(x: 64.5, y: 62), control2: CGPoint(x: 63, y: 63))
    rb.addCurve(to: CGPoint(x: 60, y: 68), control1: CGPoint(x: 63, y: 66), control2: CGPoint(x: 62.5, y: 68))
    ctx.addPath(rb)
    ctx.strokePath()

    ctx.setFillColor(hexColor(0x38BDF8).cgColor)
    ctx.fillEllipse(in: CGRect(x: 57 - 1.5, y: 62 - 1.5, width: 3, height: 3))
    ctx.restoreGState()

    ctx.restoreGState()
}

// MARK: - Exact Feature Graphic (1024x500)

func generateFeatureGraphic(isChinese: Bool, path: String) {
    let width = 1024
    let height = 500
    guard let (ctx, rep) = createBitmap(width: width, height: height) else { return }

    NSGraphicsContext.saveGraphicsState()
    NSGraphicsContext.current = NSGraphicsContext(bitmapImageRep: rep)

    let colorSpace = CGColorSpaceCreateDeviceRGB()
    let bgColors = [
        hexColor(0x0B0F19).cgColor,
        hexColor(0x0F172A).cgColor,
        hexColor(0x020617).cgColor
    ] as CFArray
    if let grad = CGGradient(colorsSpace: colorSpace, colors: bgColors, locations: [0.0, 0.5, 1.0]) {
        ctx.drawLinearGradient(grad, start: CGPoint(x: 0, y: 0), end: CGPoint(x: CGFloat(width), y: CGFloat(height)), options: [])
    }

    if let glowGrad = CGGradient(colorsSpace: colorSpace, colors: [hexColor(0x38BDF8, alpha: 0.18).cgColor, hexColor(0x000000, alpha: 0.0).cgColor] as CFArray, locations: [0.0, 1.0]) {
        ctx.drawRadialGradient(glowGrad, startCenter: CGPoint(x: 230, y: 250), startRadius: 0, endCenter: CGPoint(x: 230, y: 250), endRadius: 280, options: [])
    }

    // Draw Icon Badge on Left
    ctx.saveGState()
    ctx.translateBy(x: 110, y: 130)
    let iconBadgePath = CGPath(roundedRect: CGRect(x: 0, y: 0, width: 240, height: 240), cornerWidth: 48, cornerHeight: 48, transform: nil)
    ctx.addPath(iconBadgePath)
    ctx.clip()
    drawIcon(ctx: ctx, size: 240)
    ctx.restoreGState()

    // Text on Right
    let textX: CGFloat = 390

    let titleStr = "FileWise"
    let titleAttrs: [NSAttributedString.Key: Any] = [
        .font: NSFont.systemFont(ofSize: 52, weight: .bold),
        .foregroundColor: NSColor.white
    ]
    (titleStr as NSString).draw(at: NSPoint(x: textX, y: 295), withAttributes: titleAttrs)

    let subtitleStr = isChinese ? "极速、100% 离线的 JSON 与代码查看器" : "Fast, 100% Offline JSON & Code Viewer"
    let subAttrs: [NSAttributedString.Key: Any] = [
        .font: NSFont.systemFont(ofSize: 22, weight: .semibold),
        .foregroundColor: hexColor(0x38BDF8)
    ]
    (subtitleStr as NSString).draw(at: NSPoint(x: textX, y: 250), withAttributes: subAttrs)

    let tagStr = isChinese ? "物理零网络权限  •  无广告  •  深度代码格式化  •  自由开源" : "Zero Permissions  •  No Ads  •  Code Formatting  •  Open Source"
    let tagAttrs: [NSAttributedString.Key: Any] = [
        .font: NSFont.systemFont(ofSize: 15, weight: .medium),
        .foregroundColor: hexColor(0x94A3B8)
    ]
    (tagStr as NSString).draw(at: NSPoint(x: textX, y: 200), withAttributes: tagAttrs)

    // Pill badge: "100% Offline"
    let badgeText = isChinese ? "100% 物理零网络" : "100% Offline Sandbox"
    let badgeAttrs: [NSAttributedString.Key: Any] = [
        .font: NSFont.systemFont(ofSize: 13, weight: .bold),
        .foregroundColor: hexColor(0x34D399)
    ]
    let badgeRect = NSRect(x: textX, y: 145, width: isChinese ? 135 : 175, height: 32)
    let badgePath = NSBezierPath(roundedRect: badgeRect, xRadius: 16, yRadius: 16)
    hexColor(0x34D399, alpha: 0.15).setFill()
    badgePath.fill()
    hexColor(0x34D399, alpha: 0.5).setStroke()
    badgePath.lineWidth = 1.0
    badgePath.stroke()
    (badgeText as NSString).draw(at: NSPoint(x: textX + 16, y: 152), withAttributes: badgeAttrs)

    NSGraphicsContext.restoreGraphicsState()
    savePNG(rep: rep, path: path)
}

// MARK: - Exact Phone Screenshots (1080x1920)

struct ScreenshotContent {
    let badge: String
    let headline: String
    let subhead: String
    let cardTitle: String
    let cardSubtitle: String
    let items: [(title: String, desc: String, tag: String)]
}

func generateScreenshot(content: ScreenshotContent, path: String) {
    let width = 1080
    let height = 1920
    guard let (ctx, rep) = createBitmap(width: width, height: height) else { return }

    NSGraphicsContext.saveGraphicsState()
    NSGraphicsContext.current = NSGraphicsContext(bitmapImageRep: rep)

    let colorSpace = CGColorSpaceCreateDeviceRGB()

    // 1. Dark Modern Background
    let bgColors = [
        hexColor(0x020617).cgColor,
        hexColor(0x0F172A).cgColor,
        hexColor(0x1E1B4B).cgColor
    ] as CFArray
    if let grad = CGGradient(colorsSpace: colorSpace, colors: bgColors, locations: [0.0, 0.6, 1.0]) {
        ctx.drawLinearGradient(grad, start: CGPoint(x: 0, y: CGFloat(height)), end: CGPoint(x: CGFloat(width), y: 0), options: [])
    }

    if let glow = CGGradient(colorsSpace: colorSpace, colors: [hexColor(0x38BDF8, alpha: 0.22).cgColor, hexColor(0x000000, alpha: 0.0).cgColor] as CFArray, locations: [0.0, 1.0]) {
        ctx.drawRadialGradient(glow, startCenter: CGPoint(x: 850, y: 1650), startRadius: 0, endCenter: CGPoint(x: 850, y: 1650), endRadius: 600, options: [])
    }

    // 2. Top Header Text
    let margin: CGFloat = 90
    var currentY: CGFloat = 1750

    let badgeAttrs: [NSAttributedString.Key: Any] = [
        .font: NSFont.systemFont(ofSize: 22, weight: .bold),
        .foregroundColor: hexColor(0x38BDF8)
    ]
    let badgeSize = (content.badge as NSString).size(withAttributes: badgeAttrs)
    let badgeRect = NSRect(x: margin, y: currentY - 6, width: badgeSize.width + 36, height: 42)
    let badgePath = NSBezierPath(roundedRect: badgeRect, xRadius: 21, yRadius: 21)
    hexColor(0x38BDF8, alpha: 0.15).setFill()
    badgePath.fill()
    hexColor(0x38BDF8, alpha: 0.40).setStroke()
    badgePath.lineWidth = 1.5
    badgePath.stroke()
    (content.badge as NSString).draw(at: NSPoint(x: margin + 18, y: currentY), withAttributes: badgeAttrs)

    currentY -= 90

    let titleAttrs: [NSAttributedString.Key: Any] = [
        .font: NSFont.systemFont(ofSize: 56, weight: .bold),
        .foregroundColor: NSColor.white
    ]
    (content.headline as NSString).draw(at: NSPoint(x: margin, y: currentY), withAttributes: titleAttrs)

    currentY -= 55

    let subAttrs: [NSAttributedString.Key: Any] = [
        .font: NSFont.systemFont(ofSize: 28, weight: .medium),
        .foregroundColor: hexColor(0x94A3B8)
    ]
    (content.subhead as NSString).draw(at: NSPoint(x: margin, y: currentY), withAttributes: subAttrs)

    // 3. Phone Device Frame
    let phoneWidth: CGFloat = 900
    let phoneHeight: CGFloat = 1420
    let phoneX: CGFloat = (CGFloat(width) - phoneWidth) / 2
    let phoneY: CGFloat = -40

    ctx.saveGState()

    let shadowPath = CGPath(roundedRect: CGRect(x: phoneX, y: phoneY, width: phoneWidth, height: phoneHeight), cornerWidth: 64, cornerHeight: 64, transform: nil)
    ctx.setFillColor(hexColor(0x000000, alpha: 0.45).cgColor)
    ctx.addPath(shadowPath)
    ctx.fillPath()

    let deviceRect = CGRect(x: phoneX, y: phoneY, width: phoneWidth, height: phoneHeight)
    let devicePath = CGPath(roundedRect: deviceRect, cornerWidth: 60, cornerHeight: 60, transform: nil)
    ctx.addPath(devicePath)
    ctx.setFillColor(hexColor(0x0F172A).cgColor)
    ctx.fillPath()

    ctx.addPath(devicePath)
    ctx.setLineWidth(4)
    ctx.setStrokeColor(hexColor(0x334155).cgColor)
    ctx.strokePath()

    ctx.addPath(devicePath)
    ctx.clip()

    // Mock Top App Bar
    let mockTopBar = CGRect(x: phoneX, y: phoneY + phoneHeight - 140, width: phoneWidth, height: 140)
    ctx.setFillColor(hexColor(0x1E293B).cgColor)
    ctx.fill(mockTopBar)

    let mockTitleAttrs: [NSAttributedString.Key: Any] = [
        .font: NSFont.systemFont(ofSize: 32, weight: .bold),
        .foregroundColor: NSColor.white
    ]
    (content.cardTitle as NSString).draw(at: NSPoint(x: phoneX + 48, y: phoneY + phoneHeight - 90), withAttributes: mockTitleAttrs)

    let mockSubAttrs: [NSAttributedString.Key: Any] = [
        .font: NSFont.systemFont(ofSize: 20, weight: .regular),
        .foregroundColor: hexColor(0x38BDF8)
    ]
    (content.cardSubtitle as NSString).draw(at: NSPoint(x: phoneX + 48, y: phoneY + phoneHeight - 120), withAttributes: mockSubAttrs)

    var itemY = phoneY + phoneHeight - 210
    for (title, desc, tag) in content.items {
        let cardRect = CGRect(x: phoneX + 32, y: itemY - 110, width: phoneWidth - 64, height: 130)
        let cardPath = CGPath(roundedRect: cardRect, cornerWidth: 24, cornerHeight: 24, transform: nil)
        ctx.setFillColor(hexColor(0x1E293B, alpha: 0.7).cgColor)
        ctx.addPath(cardPath)
        ctx.fillPath()

        let itemTitleAttrs: [NSAttributedString.Key: Any] = [
            .font: NSFont.systemFont(ofSize: 28, weight: .semibold),
            .foregroundColor: NSColor.white
        ]
        (title as NSString).draw(at: NSPoint(x: phoneX + 64, y: itemY - 35), withAttributes: itemTitleAttrs)

        let itemDescAttrs: [NSAttributedString.Key: Any] = [
            .font: NSFont.systemFont(ofSize: 20, weight: .regular),
            .foregroundColor: hexColor(0x94A3B8)
        ]
        (desc as NSString).draw(at: NSPoint(x: phoneX + 64, y: itemY - 75), withAttributes: itemDescAttrs)

        if !tag.isEmpty {
            let tagAttrs: [NSAttributedString.Key: Any] = [
                .font: NSFont.systemFont(ofSize: 20, weight: .bold),
                .foregroundColor: hexColor(0x38BDF8)
            ]
            let tagWidth = (tag as NSString).size(withAttributes: tagAttrs).width
            (tag as NSString).draw(at: NSPoint(x: phoneX + phoneWidth - 64 - tagWidth - 20, y: itemY - 55), withAttributes: tagAttrs)
        }

        itemY -= 155
    }

    ctx.restoreGState()
    NSGraphicsContext.restoreGraphicsState()
    savePNG(rep: rep, path: path)
}

// MARK: - Main Execution

print("🚀 Starting FileWise pixel-exact store assets generation...")

// 1. Exact 512x512 Icon
if let (iconCtx, iconRep) = createBitmap(width: 512, height: 512) {
    drawIcon(ctx: iconCtx, size: 512)
    savePNG(rep: iconRep, path: "fastlane/metadata/android/en-US/images/icon.png")
    savePNG(rep: iconRep, path: "fastlane/metadata/android/zh-CN/images/icon.png")
}

// 2. Exact 1024x500 Feature Graphic
generateFeatureGraphic(isChinese: false, path: "fastlane/metadata/android/en-US/images/featureGraphic.png")
generateFeatureGraphic(isChinese: true, path: "fastlane/metadata/android/zh-CN/images/featureGraphic.png")

// 3. Exact 1080x1920 Phone Screenshots (en-US)
let enScreenshots: [ScreenshotContent] = [
    ScreenshotContent(
        badge: "100% OFFLINE",
        headline: "Interactive JSON Tree",
        subhead: "Collapsible nodes with instant syntax error pinpointing",
        cardTitle: "payload.json",
        cardSubtitle: "Tree View • 1,248 nodes • Valid",
        items: [
            ("data: Object", "18 entries", "▶"),
            ("users: Array [4]", "id, name, email, roles", "▶"),
            ("metadata: Object", "version, timestamp, signature", "▶"),
            ("status: \"SUCCESS\"", "HTTP 200 OK response", "✔"),
            ("cache_control: Object", "max-age=3600, public", "▶"),
            ("debug: Boolean", "false", "⚡")
        ]
    ),
    ScreenshotContent(
        badge: "CODE FORMATTING",
        headline: "Format & Beautify",
        subhead: "Full indentation, EOL, brace styles & language rules",
        cardTitle: "Code & File Formatting",
        cardSubtitle: "2 Spaces • LF • Trim Trailing Whitespace",
        items: [
            ("Indentation Style", "Spaces (2 / 4 / 8) or Tabs", "2 Spaces"),
            ("Line Endings (EOL)", "LF (Unix/macOS) or CRLF (Windows)", "LF"),
            ("Trim Trailing Whitespace", "Remove trailing whitespace on save", "ON"),
            ("Brace Placement Style", "K&R / 1TBS or Allman (New line)", "K&R"),
            ("Sort JSON Object Keys", "Sort keys alphabetically when beautifying", "ON"),
            ("Format on Save", "Auto-format files upon saving", "ON")
        ]
    ),
    ScreenshotContent(
        badge: "LARGE FILES & LOGS",
        headline: "Stream Massive Logs",
        subhead: "50MB+ sparse line indexing with full-text search",
        cardTitle: "production.log",
        cardSubtitle: "24.6 MB • 148,290 lines • UTF-8",
        items: [
            ("14:20:01.102 [INFO]", "FileWise sparse line index built in 82ms", "MATCH 1/48"),
            ("14:20:02.340 [DEBUG]", "Window page cache hit: 512 entries loaded", "CACHED"),
            ("14:20:05.811 [WARN]", "Non-blocking background search scanning...", "PROGRESS"),
            ("14:20:09.120 [INFO]", "Query matched 48 instances across document", "READY"),
            ("14:20:12.449 [DEBUG]", "Viewport anchored at line 14,200 (60 fps)", "SMOOTH"),
            ("14:20:15.890 [INFO]", "Zero network, zero memory overflow", "SECURE")
        ]
    ),
    ScreenshotContent(
        badge: "STRUCTURED DATA",
        headline: "CSV Tables & Markdown",
        subhead: "Sticky table headers, live preview & threat blocking",
        cardTitle: "analytics_report.csv",
        cardSubtitle: "Table View • 6 Columns • 1,200 Rows",
        items: [
            ("user_id | country | tier", "10892 | US | Enterprise Tier", "ROW 1"),
            ("session_duration", "48.5 minutes (avg)", "ACTIVE"),
            ("Markdown Preview", "Headers, bold text, links & syntax blocks", "RENDERED"),
            ("Threat Detection", "Pre-execution scanner blocks ELF/DEX/PE", "PROTECTED"),
            ("Offline Sandbox", "Physically stripped INTERNET permission", "SAFE"),
            ("Storage Access", "Standard Android SAF document provider", "COMPLIANT")
        ]
    )
]

// 4. Exact 1080x1920 Phone Screenshots (zh-CN)
let zhScreenshots: [ScreenshotContent] = [
    ScreenshotContent(
        badge: "100% 物理零网络",
        headline: "交互式 JSON 专家树形图",
        subhead: "自由展开折叠层级 · 精准定位行列语法错误",
        cardTitle: "payload.json",
        cardSubtitle: "树形视图 • 1,248 个节点 • 语法正确",
        items: [
            ("data: 对象", "包含 18 个字段项", "▶"),
            ("users: 数组 [4]", "id, name, email, roles", "▶"),
            ("metadata: 对象", "版本、时间戳与签名元数据", "▶"),
            ("status: \"SUCCESS\"", "HTTP 200 正常响应", "✔"),
            ("cache_control: 对象", "max-age=3600, public", "▶"),
            ("debug: 布尔值", "false", "⚡")
        ]
    ),
    ScreenshotContent(
        badge: "深度排版引擎",
        headline: "专业代码与排版规则",
        subhead: "自定义缩进、换行符、K&R/Allman 括号与保存自动排版",
        cardTitle: "代码与文件格式化",
        cardSubtitle: "2 空格 • LF • 清理行末多余空格",
        items: [
            ("缩进方式与空格数", "空格 (2 / 4 / 8) 或 制表符 (Tabs)", "2 空格"),
            ("换行符规范 (EOL)", "LF (Unix/macOS) 或 CRLF (Windows)", "LF"),
            ("清理行末多余空格", "保存与格式化时自动剔除行末空白", "已开启"),
            ("大括号排版风格", "同行末尾 (K&R) 或 独立换行 (Allman)", "K&R"),
            ("JSON 键名自然排序", "按字母字典序对所有键值排版重构", "已开启"),
            ("保存时自动排版", "点击保存时自动完成代码标准美化", "已开启")
        ]
    ),
    ScreenshotContent(
        badge: "超大日志秒开",
        headline: "50MB+ 流式日志流与检索",
        subhead: "稀疏行索引技术 · 毫秒级全文匹配与多编码自动识别",
        cardTitle: "production.log",
        cardSubtitle: "24.6 MB • 148,290 行 • UTF-8 编码",
        items: [
            ("14:20:01.102 [INFO]", "FileWise 稀疏行索引耗时 82ms 极速就绪", "第 1/48 个"),
            ("14:20:02.340 [DEBUG]", "窗口分页缓存命中：512 行平滑预拉取", "CACHED"),
            ("14:20:05.811 [WARN]", "后台无阻塞搜索线程并发扫描中...", "PROGRESS"),
            ("14:20:09.120 [INFO]", "全文共匹配到 48 处结果并高亮显示", "READY"),
            ("14:20:12.449 [DEBUG]", "视口平滑定位在第 14,200 行 (60 FPS)", "SMOOTH"),
            ("14:20:15.890 [INFO]", "物理零网络、零内存溢出风险", "SECURE")
        ]
    ),
    ScreenshotContent(
        badge: "多格式数据支持",
        headline: "CSV 表格、Markdown 与安全隔离",
        subhead: "表头冻结与横向滚动 · 渲染预览 · 恶意可执行文件拦截",
        cardTitle: "analytics_report.csv",
        cardSubtitle: "表格视图 • 6 列 • 1,200 行记录",
        items: [
            ("user_id | country | tier", "10892 | CN | 旗舰企业版", "第 1 行"),
            ("session_duration", "48.5 分钟 (平均在线)", "ACTIVE"),
            ("Markdown 排版渲染", "标题、列表、加粗、代码块与链接解析", "已渲染"),
            ("离线威胁特征扫描", "阻止直接运行 ELF/DEX/PE 危险文件", "已隔离"),
            ("完全离线沙箱保护", "Manifest 显式剥离 INTERNET 权限", "安全"),
            ("SAF 存储合规框架", "系统标准安全授权，零敏感权限声明", "合规")
        ]
    )
]

for (index, content) in enScreenshots.enumerated() {
    let path = "fastlane/metadata/android/en-US/images/phoneScreenshots/\(index + 1)_screenshot.png"
    generateScreenshot(content: content, path: path)
}

for (index, content) in zhScreenshots.enumerated() {
    let path = "fastlane/metadata/android/zh-CN/images/phoneScreenshots/\(index + 1)_screenshot.png"
    generateScreenshot(content: content, path: path)
}

print("🎉 All pixel-exact Google Play Store assets successfully generated!")
